import { useState, useEffect, useCallback, useRef } from 'react';
import {
  acquireBestGpsReading,
  detectDeviceFormFactor,
  evaluateGeofenceStatus,
  inferLocationProvider,
  mapEvaluationToState,
  nextGpsRequestId,
  GPS_STATES,
  DEFAULT_MAX_GPS_AGE_MS,
  DEFAULT_GPS_TIMEOUT_MS,
  DEFAULT_GPS_SAMPLE_COUNT,
  DEFAULT_STABILITY_JUMP_METERS,
} from '../utils/geolocation';

/**
 * Single Location Source of Truth hook for BioFence attendance pages.
 */
export function useGeofenceLocation({
  session = null,
  maxLocationAgeMs = DEFAULT_MAX_GPS_AGE_MS,
  gpsTimeoutMs = DEFAULT_GPS_TIMEOUT_MS,
  gpsSampleCount = DEFAULT_GPS_SAMPLE_COUNT,
  stabilityJumpMeters = DEFAULT_STABILITY_JUMP_METERS,
  autoAcquire = true,
  onLocationChange,
} = {}) {
  const [coords, setCoords] = useState(null);
  const [loading, setLoading] = useState(Boolean(autoAcquire));
  const [validating, setValidating] = useState(false);
  const [error, setError] = useState(null);
  const [errorCode, setErrorCode] = useState(null);
  const [statusText, setStatusText] = useState(autoAcquire ? 'Initializing GPS...' : 'Idle');
  const [readingStats, setReadingStats] = useState(null);
  const [requestId, setRequestId] = useState(null);
  const [nowMs, setNowMs] = useState(() => Date.now());

  const activeTaskRef = useRef(null);
  const activeRequestIdRef = useRef(0);
  const lastTimestampRef = useRef(null);
  const callbackRef = useRef(onLocationChange);

  useEffect(() => {
    callbackRef.current = onLocationChange;
  }, [onLocationChange]);

  useEffect(() => {
    if (!coords?.timestamp) return undefined;
    const interval = setInterval(() => {
      setNowMs(Date.now());
    }, 1000);
    return () => clearInterval(interval);
  }, [coords?.timestamp]);

  const startAcquisition = useCallback(
    (forceFresh = false) => {
      if (forceFresh && activeTaskRef.current) {
        return;
      }

      if (activeTaskRef.current) {
        activeTaskRef.current.cancel();
        activeTaskRef.current = null;
      }

      const reqId = nextGpsRequestId();
      activeRequestIdRef.current = reqId;
      setRequestId(reqId);

      setCoords(null);
      setReadingStats(null);
      setError(null);
      setErrorCode(null);
      setValidating(false);
      setLoading(true);
      setStatusText('Obtaining location...');
      if (callbackRef.current) {
        callbackRef.current(null);
      }

      const task = acquireBestGpsReading({
        requestId: reqId,
        maxStaleMs: maxLocationAgeMs,
        singleShotTimeoutMs: gpsTimeoutMs,
        maxWindowMs: gpsTimeoutMs,
        maxReadings: gpsSampleCount,
        stabilityJumpMeters,
        forceFresh,
        useCache: !forceFresh,
        minTimestampMs: forceFresh ? lastTimestampRef.current : null,
        onProgress: (progress) => {
          if (activeRequestIdRef.current !== reqId) return;
          setStatusText(progress.statusText || 'Acquiring location...');
          setReadingStats({
            requestId: reqId,
            readingsCount: progress.readingsCount,
            acceptedCount: progress.readingsCount,
            staleCount: progress.staleCount || 0,
            duplicateCount: progress.duplicateCount || 0,
            totalRejectedCount: (progress.staleCount || 0) + (progress.duplicateCount || 0),
            capturedAtIso: progress.reading?.capturedAtIso || null,
          });
        },
      });

      activeTaskRef.current = task;

      task.promise
        .then((result) => {
          if (activeRequestIdRef.current !== reqId || activeTaskRef.current !== task) {
            return;
          }
          activeTaskRef.current = null;
          setValidating(true);
          const acquiredNow = Date.now();
          setNowMs(acquiredNow);
          lastTimestampRef.current = result.timestamp;

          const newCoords = {
            latitude: result.latitude,
            longitude: result.longitude,
            timestamp: result.timestamp,
            capturedAtIso: result.capturedAtIso,
            requestId: reqId,
            sampleCount: result.acceptedCount ?? result.readingsCount,
            deviceClass: result.deviceClass || detectDeviceFormFactor(),
            locationProvider: result.locationProvider || inferLocationProvider(),
          };

          setCoords(newCoords);
          setReadingStats({
            requestId: reqId,
            readingsCount: result.readingsCount,
            acceptedCount: result.acceptedCount ?? result.readingsCount,
            staleCount: result.staleCount || 0,
            duplicateCount: result.duplicateCount || 0,
            totalRejectedCount: result.totalRejectedCount || 0,
            capturedAtIso: result.capturedAtIso,
            deviceClass: newCoords.deviceClass,
            locationProvider: newCoords.locationProvider,
            selectionReason: result.selectionReason,
            isStable: result.isStable,
            maxJumpMeters: result.maxJumpMeters,
          });
          setStatusText('GPS Location Available');
          setValidating(false);
          setLoading(false);
          if (callbackRef.current) {
            callbackRef.current(newCoords);
          }
        })
        .catch((err) => {
          if (err && err.code === 'CANCELLED') return;
          if (activeRequestIdRef.current !== reqId || activeTaskRef.current !== task) {
            return;
          }
          activeTaskRef.current = null;
          console.warn('Geolocation acquisition error:', err?.message || err);
          setError(err?.message || 'Unable to acquire GPS coordinates.');
          setErrorCode(err?.code || 'GPS_ERROR');
          setStatusText(
            err?.code === 'PERMISSION_DENIED' ? 'GPS permission denied' : 'GPS unavailable'
          );
          setValidating(false);
          setLoading(false);
          if (callbackRef.current) {
            callbackRef.current(null);
          }
        });
    },
    [maxLocationAgeMs, gpsTimeoutMs, gpsSampleCount, stabilityJumpMeters]
  );

  useEffect(() => {
    if (!autoAcquire) return undefined;
    startAcquisition(false);
    return () => {
      if (activeTaskRef.current) {
        activeTaskRef.current.cancel();
        activeTaskRef.current = null;
      }
    };
  }, [autoAcquire, startAcquisition]);

  const evaluation = evaluateGeofenceStatus({
    coords,
    session,
    maxLocationAgeMs,
    nowMs,
  });

  const state = mapEvaluationToState(evaluation, { loading, validating, error });
  const locationStatus = loading
    ? 'loading'
    : error
      ? 'unavailable'
      : evaluation.locationStatus || 'unavailable';

  return {
    state,
    locationStatus,
    GPS_STATES,
    coords,
    loading,
    validating,
    error,
    errorCode,
    statusText,
    readingStats,
    requestId,
    nowMs,
    evaluation,
    maxLocationAgeMs,
    refreshLocation: () => startAcquisition(true),
    acquireLocation: () => startAcquisition(false),
  };
}
