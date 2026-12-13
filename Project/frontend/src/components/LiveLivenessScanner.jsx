import React, { useState, useRef, useEffect, useCallback } from 'react';
import { secureAttendanceApi } from '../services/secureAttendanceApi';
import { evaluateGeofenceStatus, DEFAULT_MAX_GPS_AGE_MS } from '../utils/geolocation';
import {
  Loader2,
  AlertCircle,
  RotateCw,
  Video,
  CameraOff,
  CheckCircle2,
} from 'lucide-react';

const PASSIVE_FRAME_TARGET = 6;
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function toFriendlyWarning(rawMessage, code) {
  const msg = String(rawMessage || '').toLowerCase();
  const c = String(code || '').toUpperCase();

  if (c === 'NOT_ENROLLED' || msg.includes('not_enrolled') || msg.includes('enrollment')) {
    return {
      stage: 'Biometric Verification',
      message: 'Face enrollment is required before marking attendance. Please contact your administrator.',
    };
  }
  if (msg.includes('outside') || msg.includes('geofence') || msg.includes('radius') || msg.includes('premises')) {
    return {
      stage: 'Location Verification',
      message: 'Outside allowed radius. Please stay within the college premises.',
    };
  }
  if (msg.includes('stale') || msg.includes('expired') || msg.includes('unavailable') || msg.includes('waiting for gps') || msg.includes('location')) {
    return {
      stage: 'Location Verification',
      message: 'Location unavailable or expired. Please refresh your location.',
    };
  }
  if (msg.includes('no_face') || msg.includes('blur') || msg.includes('dark') || msg.includes('bright') || msg.includes('multiple') || msg.includes('visible')) {
    return {
      stage: 'Biometric Verification',
      message: 'Please keep your face clearly visible.',
    };
  }
  if (c === 'SPOOF' || c === 'IDENTITY_MISMATCH' || c === 'NO_MATCH' || msg.includes('spoof') || msg.includes('mismatch') || msg.includes('not match') || msg.includes('recognized')) {
    return {
      stage: 'Biometric Verification',
      message: 'Face not recognized. Please try again.',
    };
  }
  if (msg.includes('already') || msg.includes('duplicate')) {
    return {
      stage: 'Attendance Submission',
      message: 'Attendance has already been marked for this session.',
    };
  }
  if (msg.includes('capture') || msg.includes('frame')) {
    return {
      stage: 'Frame Capture',
      message: 'Could not capture live camera frames. Please retry.',
    };
  }
  if (msg.includes('reach backend') || msg.includes('network') || msg.includes('fetch')) {
    return {
      stage: 'Frame Transfer',
      message: 'Network error while transferring frames. Please check your connection and retry.',
    };
  }
  return {
    stage: 'Biometric Verification',
    message: 'Verification could not be completed. Please keep your face clearly visible and try again.',
  };
}

export const LiveLivenessScanner = ({
  session,
  locationKey,
  locationState,
  userCoords,
  maxLocationAgeMs = DEFAULT_MAX_GPS_AGE_MS,
  requestType = 'CHECK_IN',
  autoStart = true,
  onVerified,
  onError,
  onStageChange,
}) => {
  // idle | requesting_camera | camera_ready | permission_denied | camera_unavailable
  const [cameraStatus, setCameraStatus] = useState('idle');
  // idle | capturing | transferring | verifying | success | failure
  const [progressStage, setProgressStage] = useState('idle');
  const [capturedCount, setCapturedCount] = useState(0);
  const [verifying, setVerifying] = useState(false);
  const [errorInfo, setErrorInfo] = useState(null);

  const videoRef = useRef(null);
  const canvasRef = useRef(null);
  const streamRef = useRef(null);
  const isMountedRef = useRef(true);
  const openingRef = useRef(false);
  const verifyingRef = useRef(false);
  const sessionSeqRef = useRef(0);

  const notifyStage = useCallback(
    (stage) => {
      if (typeof onStageChange === 'function') {
        onStageChange(stage);
      }
    },
    [onStageChange]
  );

  const releaseStreamOnly = useCallback(() => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => {
        try {
          track.stop();
        } catch {
          // Ignore already stopped track
        }
      });
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
  }, []);

  const stopCamera = useCallback(() => {
    sessionSeqRef.current += 1;
    openingRef.current = false;
    verifyingRef.current = false;
    releaseStreamOnly();
    if (isMountedRef.current) {
      setCameraStatus('idle');
      setVerifying(false);
    }
  }, [releaseStreamOnly]);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
      stopCamera();
    };
  }, [stopCamera]);

  const waitForVideoReady = async (video, seq) => {
    const deadline = Date.now() + 5000;
    while (Date.now() < deadline) {
      if (!isMountedRef.current || sessionSeqRef.current !== seq) {
        throw new Error('Camera cancelled.');
      }
      if (video && video.readyState >= 2 && video.videoWidth > 0 && video.videoHeight > 0) {
        return;
      }
      await sleep(40);
    }
    throw new Error('Camera video stream timed out.');
  };

  const openCameraStream = useCallback(async () => {
    // Always stop previous stream tracks before reopening to prevent duplicate streams / camera-in-use
    if (streamRef.current) {
      releaseStreamOnly();
    }
    if (openingRef.current) return;

    if (typeof window !== 'undefined' && window.isSecureContext === false) {
      const info = { stage: 'Camera Initialization', message: 'Camera requires a secure HTTPS connection.' };
      setErrorInfo(info);
      setCameraStatus('camera_unavailable');
      if (onError) onError(info.message);
      return;
    }

    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      const info = { stage: 'Camera Initialization', message: 'Camera is unavailable in this browser.' };
      setErrorInfo(info);
      setCameraStatus('camera_unavailable');
      if (onError) onError(info.message);
      return;
    }

    openingRef.current = true;
    const seq = sessionSeqRef.current;
    setCameraStatus('requesting_camera');
    setProgressStage('idle');
    setErrorInfo(null);
    notifyStage('camera_starting');

    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: 'user',
          width: { ideal: 640 },
          height: { ideal: 480 },
        },
        audio: false,
      });

      if (!isMountedRef.current || sessionSeqRef.current !== seq) {
        stream.getTracks().forEach((t) => {
          try { t.stop(); } catch {}
        });
        return;
      }

      streamRef.current = stream;
      const videoEl = videoRef.current;
      if (!videoEl) {
        stream.getTracks().forEach((t) => {
          try { t.stop(); } catch {}
        });
        streamRef.current = null;
        throw new Error('Camera preview is unavailable.');
      }

      videoEl.srcObject = stream;
      videoEl.muted = true;
      videoEl.playsInline = true;
      await videoEl.play().catch(() => {
        throw new Error('Unable to start camera preview.');
      });
      await waitForVideoReady(videoEl, seq);

      if (!isMountedRef.current || sessionSeqRef.current !== seq) {
        releaseStreamOnly();
        return;
      }

      setCameraStatus('camera_ready');
      notifyStage('camera_ready');
    } catch (err) {
      if (!isMountedRef.current || sessionSeqRef.current !== seq) return;
      releaseStreamOnly();
      const isPermDenied =
        err?.name === 'NotAllowedError' ||
        err?.name === 'PermissionDeniedError' ||
        /denied|permission/i.test(err?.message || '');
      const info = {
        stage: 'Camera Initialization',
        message: isPermDenied
          ? 'Camera permission denied. Allow camera access in your browser settings and retry.'
          : 'Camera initialization failed. Ensure no other app is using the camera and retry.',
      };
      setCameraStatus(isPermDenied ? 'permission_denied' : 'camera_unavailable');
      setErrorInfo(info);
      notifyStage('camera_error');
      if (onError) onError(info.message);
    } finally {
      openingRef.current = false;
    }
  }, [notifyStage, onError, releaseStreamOnly]);

  // Open or reopen camera when session or selected location changes
  useEffect(() => {
    stopCamera();
    setErrorInfo(null);
    setProgressStage('idle');
    setCapturedCount(0);
    if (autoStart && session?.id) {
      openCameraStream();
    }
  }, [session?.id, locationKey, autoStart, openCameraStream, stopCamera]);

  const grabLiveFrameBlob = () =>
    new Promise((resolve, reject) => {
      const video = videoRef.current;
      if (!video || video.readyState < 2 || video.videoWidth === 0) {
        reject(new Error('Camera stream is not ready for frame capture.'));
        return;
      }
      const maxW = 480;
      const srcW = video.videoWidth || 480;
      const srcH = video.videoHeight || 360;
      const scale = srcW > maxW ? maxW / srcW : 1;
      const targetW = Math.round(srcW * scale);
      const targetH = Math.round(srcH * scale);

      if (!canvasRef.current) {
        canvasRef.current = document.createElement('canvas');
      }
      const canvas = canvasRef.current;
      if (canvas.width !== targetW) canvas.width = targetW;
      if (canvas.height !== targetH) canvas.height = targetH;
      const ctx = canvas.getContext('2d');
      ctx.drawImage(video, 0, 0, targetW, targetH);
      canvas.toBlob(
        (blob) => {
          if (blob) resolve(blob);
          else reject(new Error('Failed to capture live frame from camera.'));
        },
        'image/jpeg',
        0.82
      );
    });

  const activeCoords = locationState ? locationState.coords : userCoords;
  const geoCheck = locationState
    ? locationState.evaluation
    : evaluateGeofenceStatus({
        coords: activeCoords,
        session,
        maxLocationAgeMs,
      });

  const canMarkAttendance =
    Boolean(session?.id) &&
    cameraStatus === 'camera_ready' &&
    Boolean(activeCoords) &&
    geoCheck.verified &&
    !verifying &&
    !(locationState && locationState.loading);

  const handleMarkAttendance = useCallback(async () => {
    if (verifyingRef.current) return;

    if (!session?.id) {
      setErrorInfo({ stage: 'Section Selection', message: 'Please select a section first.' });
      return;
    }

    if (!activeCoords || !geoCheck.verified) {
      const info = {
        stage: 'Location Verification',
        message:
          geoCheck.status === 'OUTSIDE'
            ? 'Outside allowed radius. Please stay within the college premises.'
            : 'Location unavailable or expired. Please refresh your location.',
      };
      setErrorInfo(info);
      if (onError) onError(info.message);
      return;
    }

    if (!streamRef.current) {
      await openCameraStream();
      if (!streamRef.current) return;
    }

    verifyingRef.current = true;
    setVerifying(true);
    setErrorInfo(null);
    setCapturedCount(0);
    const seq = sessionSeqRef.current;

    try {
      setProgressStage('capturing');
      notifyStage('capturing');

      const frames = [];
      const timestampsMs = [];
      const startMs = performance.now();

      for (let i = 0; i < PASSIVE_FRAME_TARGET; i++) {
        if (!isMountedRef.current || sessionSeqRef.current !== seq) return;
        const blob = await grabLiveFrameBlob();
        frames.push(blob);
        timestampsMs.push(Math.round(performance.now() - startMs));
        setCapturedCount(frames.length);
        if (i < PASSIVE_FRAME_TARGET - 1) {
          await sleep(125);
        }
      }

      if (!isMountedRef.current || sessionSeqRef.current !== seq) return;
      const captureDurationMs = Math.max(1, Math.round(performance.now() - startMs));

      setProgressStage('transferring');
      notifyStage('transferring');

      const locRes = await secureAttendanceApi.verifyLocation(session.id, {
        lat: activeCoords.latitude,
        lng: activeCoords.longitude,
        clientTimestamp: activeCoords.timestamp,
        requestType,
      });

      if (!isMountedRef.current || sessionSeqRef.current !== seq) return;
      const locationToken = locRes.data.locationToken;

      setProgressStage('verifying');
      notifyStage('verifying');

      const verifyRes = await secureAttendanceApi.verifyFace(session.id, {
        locationToken,
        frames,
        meta: { timestamps_ms: timestampsMs, mode: 'PASSIVE_CNN' },
        requestType,
        cameraCaptureMs: captureDurationMs,
        deviceInfo: navigator.userAgent,
      });

      if (!isMountedRef.current || sessionSeqRef.current !== seq) return;

      setProgressStage('success');
      notifyStage('success');
      stopCamera();
      if (onVerified) {
        onVerified(verifyRes.data);
      }
    } catch (err) {
      if (!isMountedRef.current || sessionSeqRef.current !== seq) return;
      setProgressStage('failure');
      notifyStage('failure');
      const errCode = err?.data?.details?.verificationStatus || err?.data?.error || null;
      const friendly = toFriendlyWarning(err?.message, errCode);
      setErrorInfo(friendly);
      if (onError) onError(friendly.message);
    } finally {
      verifyingRef.current = false;
      if (isMountedRef.current) {
        setVerifying(false);
      }
    }
  }, [session, activeCoords, geoCheck, requestType, openCameraStream, stopCamera, notifyStage, onVerified, onError]);

  const isCameraActive = cameraStatus === 'camera_ready';

  const getRuntimeStatusLabel = () => {
    if (cameraStatus === 'requesting_camera') return 'Camera starting...';
    if (progressStage === 'capturing') return `Capturing frame ${capturedCount}/${PASSIVE_FRAME_TARGET}...`;
    if (progressStage === 'transferring') return 'Transferring frames...';
    if (progressStage === 'verifying') return 'Biometric verification in progress...';
    if (progressStage === 'success') return 'Verification success';
    if (progressStage === 'failure') return 'Verification failure';
    if (isCameraActive) return 'Camera ready';
    return 'Camera idle';
  };

  return (
    <div className="space-y-4">
      {/* Runtime Progress Bar */}
      <div className="max-w-xl mx-auto flex flex-wrap items-center justify-between gap-2 text-xs px-3 py-2 rounded-lg bg-slate-950 border border-slate-800 text-slate-300">
        <span className="font-medium">Camera &amp; Verification Status:</span>
        <span
          data-testid="camera-runtime-status"
          className={`font-semibold inline-flex items-center gap-1.5 ${
            progressStage === 'success'
              ? 'text-emerald-400'
              : progressStage === 'failure'
                ? 'text-amber-400'
                : isCameraActive
                  ? 'text-emerald-400'
                  : 'text-blue-400'
          }`}
        >
          {(cameraStatus === 'requesting_camera' || verifying) && (
            <Loader2 size={13} className="animate-spin" />
          )}
          {progressStage === 'success' && <CheckCircle2 size={13} />}
          <span>{getRuntimeStatusLabel()}</span>
        </span>
      </div>

      {/* Live Camera Viewport */}
      <div className="relative w-full aspect-[4/3] max-w-xl mx-auto bg-slate-950 rounded-xl overflow-hidden border border-slate-800 flex items-center justify-center shadow-sm">
        <video
          ref={videoRef}
          autoPlay
          playsInline
          muted
          data-testid="live-camera-video"
          className={`w-full h-full object-cover -scale-x-100 ${
            isCameraActive ? 'opacity-100' : 'opacity-0 pointer-events-none absolute inset-0'
          }`}
        />

        {cameraStatus === 'requesting_camera' && (
          <div className="p-6 text-center space-y-2">
            <Loader2 size={28} className="animate-spin text-blue-500 mx-auto" />
            <p className="text-sm font-medium text-slate-200">Camera starting...</p>
          </div>
        )}

        {(cameraStatus === 'permission_denied' || cameraStatus === 'camera_unavailable') && (
          <div className="p-6 text-center max-w-sm space-y-3">
            <CameraOff size={32} className="text-amber-500 mx-auto" />
            <p className="text-sm font-medium text-slate-200">
              {cameraStatus === 'permission_denied'
                ? 'Camera permission denied'
                : 'Camera initialization failed'}
            </p>
            <button
              type="button"
              onClick={openCameraStream}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold cursor-pointer"
            >
              <RotateCw size={14} />
              <span>Retry Camera</span>
            </button>
          </div>
        )}

        {cameraStatus === 'idle' && (
          <div className="p-6 text-center space-y-3">
            <Video size={28} className="text-slate-400 mx-auto" />
            <button
              type="button"
              onClick={openCameraStream}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-blue-600 hover:bg-blue-500 text-white text-xs font-semibold cursor-pointer"
            >
              <Video size={14} />
              <span>Open Camera</span>
            </button>
          </div>
        )}
      </div>

      {/* Explicit Mark Attendance Action */}
      <div className="max-w-xl mx-auto flex flex-col sm:flex-row items-stretch sm:items-center justify-center gap-2.5 sm:gap-3">
        <button
          type="button"
          onClick={handleMarkAttendance}
          disabled={!canMarkAttendance}
          className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-6 py-2.5 rounded-lg bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold disabled:opacity-50 transition-colors cursor-pointer"
        >
          {verifying ? <Loader2 size={16} className="animate-spin" /> : <Video size={16} />}
          <span>{verifying ? 'Verifying...' : 'Mark Attendance'}</span>
        </button>

        {isCameraActive && !verifying && (
          <button
            type="button"
            onClick={openCameraStream}
            className="w-full sm:w-auto inline-flex items-center justify-center gap-1.5 px-3.5 py-2.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 border border-slate-700 text-xs font-medium cursor-pointer"
          >
            <RotateCw size={13} />
            <span>Reopen Camera</span>
          </button>
        )}
      </div>

      {/* Actionable Runtime Warning / Error Directly Below Camera */}
      {errorInfo && (
        <div
          role="alert"
          className="max-w-xl mx-auto p-3 rounded-lg bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800 text-amber-900 dark:text-amber-200 text-xs flex flex-wrap items-center justify-between gap-2"
        >
          <div className="flex items-center gap-2">
            <AlertCircle size={16} className="shrink-0 text-amber-600 dark:text-amber-400" />
            <span>
              <strong>{errorInfo.stage}:</strong> {errorInfo.message}
            </span>
          </div>
          {!verifying && isCameraActive && (
            <button
              type="button"
              onClick={handleMarkAttendance}
              disabled={!canMarkAttendance}
              className="font-semibold underline shrink-0 disabled:opacity-50"
            >
              Retry
            </button>
          )}
        </div>
      )}
    </div>
  );
};
