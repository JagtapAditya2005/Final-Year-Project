import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { api } from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { LiveLivenessScanner } from '../components/LiveLivenessScanner';
import {
  DEFAULT_MAX_GPS_AGE_MS,
  DEFAULT_GPS_TIMEOUT_MS,
  DEFAULT_GPS_SAMPLE_COUNT,
  DEFAULT_STABILITY_JUMP_METERS,
  isValidCoordinates,
} from '../utils/geolocation';
import { useGeofenceLocation } from '../hooks/useGeofenceLocation';
import { StatusBadge } from '../components/StatusBadge';
import { EmptyState } from '../components/EmptyState';
import { CardSkeleton } from '../components/Skeleton';
import {
  CheckCircle2,
  Clock,
  LogIn,
  LogOut,
  Fingerprint,
  MapPin,
  AlertCircle,
  RotateCw,
  Loader2,
} from 'lucide-react';

function extractValidLocations(session) {
  if (!session) return [];
  if (Array.isArray(session.locations) && session.locations.length > 0) {
    return session.locations.filter(
      (loc) =>
        loc &&
        isValidCoordinates(Number(loc.centerLatitude), Number(loc.centerLongitude)) &&
        Number(loc.permittedRadiusMeters) > 0
    );
  }
  if (
    isValidCoordinates(Number(session.centerLatitude), Number(session.centerLongitude)) &&
    Number(session.permittedRadiusMeters) > 0
  ) {
    return [
      {
        id: String(session.id),
        name: session.locationName || session.description || session.name || 'Campus Perimeter',
        centerLatitude: Number(session.centerLatitude),
        centerLongitude: Number(session.centerLongitude),
        permittedRadiusMeters: Number(session.permittedRadiusMeters),
      },
    ];
  }
  return [];
}

export const AttendanceMarkingPage = () => {
  const toast = useToast();
  const { user } = useAuth();

  const [sessions, setSessions] = useState([]);
  const [selectedSessionId, setSelectedSessionId] = useState('');
  const [selectedLocationId, setSelectedLocationId] = useState('');
  const [requestType, setRequestType] = useState('CHECK_IN');
  const [maxLocationAgeMs, setMaxLocationAgeMs] = useState(DEFAULT_MAX_GPS_AGE_MS);
  const [gpsTimeoutMs, setGpsTimeoutMs] = useState(DEFAULT_GPS_TIMEOUT_MS);
  const [gpsSampleCount, setGpsSampleCount] = useState(DEFAULT_GPS_SAMPLE_COUNT);
  const [stabilityJumpMeters, setStabilityJumpMeters] = useState(DEFAULT_STABILITY_JUMP_METERS);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [biometricStatus, setBiometricStatus] = useState(null);
  const [cameraStage, setCameraStage] = useState('idle');
  const [locationReadyKey, setLocationReadyKey] = useState(null);

  const [markingResult, setMarkingResult] = useState(null);
  const [recentRecords, setRecentRecords] = useState([]);

  const fetchInitialData = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const [sessRes, recRes, polRes] = await Promise.all([
        api.sessions.getActive(),
        api.reports.getAttendance({ page: 0, size: 25 }).catch(() => ({ data: { content: [] } })),
        api.policies.getActive().catch(() => ({ data: null })),
      ]);

      if (polRes?.success && polRes?.data) {
        const p = polRes.data;
        if (Number(p.maxLocationAgeSeconds) > 0) setMaxLocationAgeMs(Number(p.maxLocationAgeSeconds) * 1000);
        if (Number(p.gpsAcquisitionTimeoutMs) > 0) {
          setGpsTimeoutMs(Math.max(Number(p.gpsAcquisitionTimeoutMs), DEFAULT_GPS_TIMEOUT_MS));
        }
        if (Number(p.gpsSampleCount) > 0) setGpsSampleCount(Number(p.gpsSampleCount));
        if (Number(p.minLocationStabilityMeters) > 0) setStabilityJumpMeters(Number(p.minLocationStabilityMeters));
      }

      if (sessRes.success && sessRes.data) {
        const dept = user?.department?.trim()?.toLowerCase();
        const isStaff = user?.role === 'ROLE_STAFF';
        const filtered =
          isStaff && dept
            ? sessRes.data.filter(
                (s) =>
                  !s.department ||
                  s.department.trim() === '' ||
                  s.department.trim().toLowerCase() === 'all' ||
                  s.department.trim().toLowerCase() === dept
              )
            : sessRes.data;
        setSessions(filtered);
      }
      if (recRes?.data?.content) {
        setRecentRecords(recRes.data.content);
      }

      if (user?.staffProfileId || user?.staffCode) {
        try {
          const bioRes = await api.staff.getMyBiometricStatus();
          if (bioRes?.success && bioRes?.data) {
            setBiometricStatus(bioRes.data);
          }
        } catch {
          // Non-staff admin accounts might not have a linked staffProfileId
        }
      }
    } catch (err) {
      const msg = err.message || 'Failed to load assigned attendance sections.';
      setLoadError(msg);
      toast.error('Section Load Error', msg);
    } finally {
      setLoading(false);
    }
  }, [toast, user?.staffProfileId, user?.staffCode, user?.department, user?.role]);

  useEffect(() => {
    fetchInitialData();
  }, [fetchInitialData]);

  const selectedSession = selectedSessionId
    ? sessions.find((s) => s.id.toString() === selectedSessionId) || null
    : null;

  const availableLocations = useMemo(
    () => extractValidLocations(selectedSession),
    [selectedSession]
  );

  // Auto-select location if exactly 1 valid registered location exists; require choice if > 1
  useEffect(() => {
    if (!selectedSession) {
      setSelectedLocationId('');
      return;
    }
    if (availableLocations.length === 1) {
      setSelectedLocationId(String(availableLocations[0].id));
    } else {
      setSelectedLocationId('');
    }
  }, [selectedSession, availableLocations]);

  const selectedLocation = useMemo(
    () => availableLocations.find((l) => String(l.id) === String(selectedLocationId)) || null,
    [availableLocations, selectedLocationId]
  );

  const currentSessionRecord = selectedSession
    ? recentRecords.find((r) => String(r.sessionId) === String(selectedSession.id))
    : null;

  const isAlreadyMarkedForAction = Boolean(
    currentSessionRecord &&
      (requestType === 'CHECK_OUT'
        ? currentSessionRecord.checkOutAt != null
        : currentSessionRecord.status === 'PRESENT' ||
          currentSessionRecord.status === 'MANUALLY_VERIFIED' ||
          currentSessionRecord.status === 'HALF_DAY')
  );

  const shouldAcquireLocation = Boolean(
    selectedSession && selectedLocation && !isAlreadyMarkedForAction && !markingResult
  );

  const locationSessionProxy = useMemo(() => {
    if (!selectedSession || !selectedLocation) return null;
    return {
      ...selectedSession,
      centerLatitude: selectedLocation.centerLatitude,
      centerLongitude: selectedLocation.centerLongitude,
      permittedRadiusMeters: selectedLocation.permittedRadiusMeters,
    };
  }, [selectedSession, selectedLocation]);

  const locationState = useGeofenceLocation({
    session: locationSessionProxy,
    maxLocationAgeMs,
    gpsTimeoutMs,
    gpsSampleCount,
    stabilityJumpMeters,
    autoAcquire: shouldAcquireLocation,
  });

  const handleVerified = (data) => {
    setMarkingResult(data);
    const label = requestType === 'CHECK_OUT' ? 'Check-Out Recorded' : 'Attendance Marked Successfully!';
    toast.success(label, 'Your attendance has been recorded.');
    fetchInitialData();
  };

  const isNotEnrolled =
    biometricStatus && biometricStatus.status && biometricStatus.status !== 'ENROLLED';

  const formatDate = (iso) => (iso ? new Date(iso).toLocaleDateString() : '—');
  const formatTime = (iso) => (iso ? new Date(iso).toLocaleTimeString() : '—');

  const activeSelectionKey =
    selectedSession && selectedLocation ? `${selectedSession.id}:${selectedLocation.id}` : null;

  useEffect(() => {
    if (
      activeSelectionKey &&
      !locationState.loading &&
      (locationState.coords || locationState.error) &&
      locationReadyKey !== activeSelectionKey
    ) {
      setLocationReadyKey(activeSelectionKey);
    }
  }, [activeSelectionKey, locationState.loading, locationState.coords, locationState.error, locationReadyKey]);

  const locationCheckCompleted = Boolean(
    activeSelectionKey &&
      (locationReadyKey === activeSelectionKey ||
        (!locationState.loading && (locationState.coords || locationState.error)))
  );

  const stepStatuses = [
    { label: '1. Select Section', done: Boolean(selectedSession) },
    { label: '2. Select Location', done: Boolean(selectedLocation) },
    {
      label: '3. Verify Location',
      done: Boolean(selectedLocation && locationState.locationStatus === 'available' && locationState.evaluation?.verified),
    },
    {
      label: '4. Live Camera',
      done: cameraStage === 'camera_ready' || cameraStage === 'capturing' || cameraStage === 'transferring' || cameraStage === 'verifying' || Boolean(markingResult),
    },
    {
      label: '5. Biometric Check',
      done: Boolean(markingResult),
    },
  ];

  return (
    <div className="space-y-6 max-w-4xl mx-auto">
      {/* Header */}
      <div className="pb-4 border-b border-slate-200 dark:border-slate-800">
        <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
          Mark Attendance
        </h1>
        <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
          Follow the steps below: Select Section, verify Location, and complete live camera verification.
        </p>
      </div>

      {/* Workflow Step Indicator */}
      <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 text-[11px]">
        {stepStatuses.map((step) => (
          <div
            key={step.label}
            className={`px-3 py-2 rounded-lg border font-medium flex items-center gap-1.5 last:col-span-2 sm:last:col-span-1 ${
              step.done
                ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-600 dark:text-emerald-400'
                : 'bg-slate-900 border-slate-800 text-slate-400'
            }`}
          >
            <CheckCircle2 size={13} className={step.done ? 'text-emerald-500 shrink-0' : 'text-slate-600 shrink-0'} />
            <span className="truncate">{step.label}</span>
          </div>
        ))}
      </div>

      {/* Enrollment Warning Banner */}
      {isNotEnrolled && (
        <div
          role="alert"
          className="p-4 rounded-xl bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800 flex items-start gap-3"
        >
          <Fingerprint size={20} className="text-amber-600 dark:text-amber-400 shrink-0 mt-0.5" />
          <div className="text-sm text-amber-900 dark:text-amber-200">
            <p className="font-semibold">Face Enrollment Required</p>
            <p className="text-xs mt-1 text-amber-800 dark:text-amber-300">
              Please complete your face enrollment from your Profile page or contact your administrator.
            </p>
          </div>
        </div>
      )}

      {loading ? (
        <CardSkeleton count={1} />
      ) : loadError ? (
        <div
          role="alert"
          className="p-5 rounded-xl bg-red-50 dark:bg-red-950/30 border border-red-200 dark:border-red-800 flex items-center justify-between gap-4 text-sm text-red-700 dark:text-red-300"
        >
          <div className="flex items-center gap-2">
            <AlertCircle size={18} />
            <span>Section Loading Error: {loadError}</span>
          </div>
          <button
            type="button"
            onClick={fetchInitialData}
            className="px-3 py-1.5 rounded-lg bg-red-600 text-white text-xs font-semibold cursor-pointer"
          >
            Retry
          </button>
        </div>
      ) : sessions.length === 0 ? (
        <EmptyState
          icon={Clock}
          title="No assigned attendance sections"
          description="There are currently no open attendance sections assigned to your account."
        />
      ) : (
        <div className="space-y-6">
          {/* Step 1 & Step 2: Section Selection + Registered Location Selection */}
          <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4 shadow-xs">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="flex-1">
                <label
                  htmlFor="attendance-session-select"
                  className="block text-xs font-semibold uppercase tracking-wider text-slate-400 mb-1.5"
                >
                  1. Select Section
                </label>
                <select
                  id="attendance-session-select"
                  value={selectedSessionId}
                  onChange={(e) => {
                    setSelectedSessionId(e.target.value);
                    setMarkingResult(null);
                    setCameraStage('idle');
                  }}
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-sm text-slate-100 focus:outline-hidden focus:ring-2 focus:ring-blue-500"
                >
                  <option value="">-- Select a section --</option>
                  {sessions.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name} ({s.department || 'All Departments'})
                    </option>
                  ))}
                </select>
              </div>

              {selectedSession && !markingResult && (
                <div className="flex flex-wrap gap-2 sm:pt-5">
                  <button
                    type="button"
                    onClick={() => {
                      setRequestType('CHECK_IN');
                      setMarkingResult(null);
                    }}
                    className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-lg text-xs font-semibold border transition-all cursor-pointer ${
                      requestType === 'CHECK_IN'
                        ? 'bg-blue-600 text-white border-blue-600'
                        : 'bg-slate-950 text-slate-300 border-slate-700 hover:bg-slate-800'
                    }`}
                  >
                    <LogIn size={14} />
                    <span>Check-In</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setRequestType('CHECK_OUT');
                      setMarkingResult(null);
                    }}
                    className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-lg text-xs font-semibold border transition-all cursor-pointer ${
                      requestType === 'CHECK_OUT'
                        ? 'bg-indigo-600 text-white border-indigo-600'
                        : 'bg-slate-950 text-slate-300 border-slate-700 hover:bg-slate-800'
                    }`}
                  >
                    <LogOut size={14} />
                    <span>Check-Out</span>
                  </button>
                </div>
              )}
            </div>

            {/* Step 2: Registered Location Selection */}
            {selectedSession && !markingResult && !isAlreadyMarkedForAction && (
              <div className="pt-3 border-t border-slate-800">
                {availableLocations.length === 0 ? (
                  <div role="alert" className="p-3 rounded-lg bg-red-500/10 border border-red-500/30 text-xs text-red-400 flex items-center gap-2">
                    <AlertCircle size={15} />
                    <span>Registered location for this section is missing or invalid. Please contact your administrator.</span>
                  </div>
                ) : availableLocations.length === 1 ? (
                  <div className="flex flex-wrap items-center justify-between gap-2 text-xs bg-slate-950 border border-slate-800 rounded-lg px-3.5 py-2.5">
                    <span className="text-slate-400">2. Registered Location:</span>
                    <span className="font-semibold text-slate-100">{availableLocations[0].name}</span>
                  </div>
                ) : (
                  <div>
                    <label
                      htmlFor="attendance-location-select"
                      className="block text-xs font-semibold uppercase tracking-wider text-slate-400 mb-1.5"
                    >
                      2. Select Location
                    </label>
                    <select
                      id="attendance-location-select"
                      value={selectedLocationId}
                      onChange={(e) => setSelectedLocationId(e.target.value)}
                      className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-sm text-slate-100 focus:outline-hidden focus:ring-2 focus:ring-blue-500"
                    >
                      <option value="">-- Select a registered location --</option>
                      {availableLocations.map((loc) => (
                        <option key={loc.id} value={loc.id}>
                          {loc.name}
                        </option>
                      ))}
                    </select>
                  </div>
                )}
              </div>
            )}
          </div>

          {/* Step 3: Location Result (No Coordinates Shown!) */}
          {selectedSession && selectedLocation && !markingResult && !isAlreadyMarkedForAction && (
            <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3 shadow-xs">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div className="flex items-center gap-2 min-w-0">
                  <MapPin size={17} className="text-blue-400 shrink-0" />
                  <h2 className="text-sm font-semibold text-slate-100 break-words">
                    3. Location Verification — {selectedLocation.name}
                  </h2>
                </div>
                <button
                  type="button"
                  onClick={locationState.refreshLocation}
                  disabled={locationState.loading}
                  className="w-full sm:w-auto inline-flex items-center justify-center gap-1.5 px-3.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700 text-xs font-medium disabled:opacity-50 cursor-pointer shrink-0"
                >
                  <RotateCw size={13} className={locationState.loading ? 'animate-spin' : ''} />
                  <span>{locationState.loading ? 'Checking Location...' : 'Refresh Location'}</span>
                </button>
              </div>

              {locationState.loading ? (
                <div className="p-4 rounded-lg bg-slate-950 border border-slate-800 flex items-center gap-2.5 text-xs text-slate-300">
                  <Loader2 size={16} className="animate-spin text-blue-400 shrink-0" />
                  <span>Location status: <strong>loading</strong> ({Math.round(gpsTimeoutMs / 1000)}s max wait)...</span>
                </div>
              ) : locationState.error ? (
                <div
                  role="alert"
                  className="p-3.5 rounded-lg bg-red-500/10 border border-red-500/30 text-xs text-red-300 flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div>
                    <p className="font-semibold">Location status: unavailable</p>
                    <p className="mt-0.5">{locationState.error}</p>
                  </div>
                  <button
                    type="button"
                    onClick={locationState.refreshLocation}
                    className="px-3 py-1.5 rounded-md bg-red-600 hover:bg-red-500 text-white font-semibold shrink-0 cursor-pointer"
                  >
                    Retry
                  </button>
                </div>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                  <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                    <span className="text-slate-400 block">Distance Difference</span>
                    <span className="font-mono text-base font-bold text-slate-100 mt-0.5 block">
                      {locationState.evaluation?.distanceMeters != null
                        ? `${locationState.evaluation.distanceMeters.toFixed(1)} m`
                        : '—'}
                    </span>
                  </div>
                  <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                    <span className="text-slate-400 block">Geofence Result</span>
                    <span
                      className={`font-bold text-base mt-0.5 block ${
                        locationState.evaluation?.verified ? 'text-emerald-400' : 'text-red-400'
                      }`}
                    >
                      {locationState.evaluation?.verified ? 'PASS' : 'FAIL'}
                    </span>
                    <span className="text-[11px] text-slate-400">
                      {locationState.evaluation?.verified ? 'Within allowed radius' : 'Outside allowed radius'}
                    </span>
                  </div>
                  <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                    <span className="text-slate-400 block">Location Status</span>
                    <span
                      className={`font-semibold text-sm mt-0.5 block capitalize ${
                        locationState.locationStatus === 'available'
                          ? 'text-emerald-400'
                          : 'text-amber-400'
                      }`}
                    >
                      {locationState.locationStatus}
                    </span>
                    <span className="text-[11px] text-slate-400">
                      {locationState.evaluation?.isFresh
                        ? `Valid for ${locationState.evaluation.remainingValiditySeconds}s (${locationState.evaluation.ageSeconds}s old)`
                        : 'Expired (>120s)'}
                    </span>
                  </div>
                </div>
              )}
            </div>
          )}

          {/* State: Attendance Successful */}
          {selectedSession && markingResult && (
            <div
              role="status"
              className="rounded-xl p-6 bg-emerald-50 dark:bg-emerald-950/30 border border-emerald-200 dark:border-emerald-800 shadow-xs space-y-5"
            >
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-full bg-emerald-100 dark:bg-emerald-900/50 text-emerald-600 dark:text-emerald-400 shrink-0">
                  <CheckCircle2 size={24} />
                </div>
                <div>
                  <h2 className="text-lg font-bold text-slate-900 dark:text-slate-100">
                    Attendance Marked Successfully!
                  </h2>
                  <p className="text-xs text-emerald-800 dark:text-emerald-300">
                    Your attendance has been recorded.
                  </p>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                <div className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-slate-800 min-w-0">
                  <span className="text-slate-500 block">Employee Name</span>
                  <span className="font-semibold text-slate-900 dark:text-slate-100">
                    {markingResult.staffName || user?.fullName || '—'}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-slate-800">
                  <span className="text-slate-500 block">Employee ID</span>
                  <span className="font-mono font-semibold text-slate-900 dark:text-slate-100">
                    {markingResult.staffCode || user?.staffCode || '—'}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-slate-800">
                  <span className="text-slate-500 block">Session Name</span>
                  <span className="font-semibold text-slate-900 dark:text-slate-100">
                    {selectedSession.name}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-slate-800">
                  <span className="text-slate-500 block">Attendance Date</span>
                  <span className="font-mono font-semibold text-slate-900 dark:text-slate-100">
                    {formatDate(markingResult.markedAt)}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-slate-800">
                  <span className="text-slate-500 block">Check-In Time</span>
                  <span className="font-mono font-semibold text-slate-900 dark:text-slate-100">
                    {formatTime(markingResult.markedAt)}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-white dark:bg-slate-900 border border-emerald-200 dark:border-slate-800">
                  <span className="text-slate-500 block">Attendance Status</span>
                  <span className="font-semibold text-emerald-700 dark:text-emerald-400">
                    {markingResult.status || 'PRESENT'}
                  </span>
                </div>
              </div>
            </div>
          )}

          {/* State: Attendance Already Marked */}
          {selectedSession && !markingResult && isAlreadyMarkedForAction && currentSessionRecord && (
            <div
              role="status"
              className="rounded-xl p-6 bg-slate-900 border border-slate-800 shadow-xs space-y-5"
            >
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-3 min-w-0">
                  <div className="p-2.5 rounded-full bg-emerald-500/15 text-emerald-400 shrink-0">
                    <CheckCircle2 size={24} />
                  </div>
                  <div>
                    <h2 className="text-lg font-bold text-slate-100">
                      Attendance Already Marked
                    </h2>
                    <p className="text-xs text-slate-400">
                      Your attendance for this session has already been recorded.
                    </p>
                  </div>
                </div>
                <StatusBadge status={currentSessionRecord.status} size="sm" />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                <div className="p-3 rounded-lg bg-slate-950 border border-slate-800 min-w-0">
                  <span className="text-slate-500 block">Employee Name</span>
                  <span className="font-semibold text-slate-100">
                    {currentSessionRecord.staffName || user?.fullName || '—'}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                  <span className="text-slate-500 block">Employee ID</span>
                  <span className="font-mono font-semibold text-slate-100">
                    {currentSessionRecord.staffCode || user?.staffCode || '—'}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                  <span className="text-slate-500 block">Session Name</span>
                  <span className="font-semibold text-slate-100">
                    {currentSessionRecord.sessionName || selectedSession.name}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                  <span className="text-slate-500 block">Attendance Date</span>
                  <span className="font-mono font-semibold text-slate-100">
                    {formatDate(currentSessionRecord.markedAt)}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                  <span className="text-slate-500 block">Check-In Time</span>
                  <span className="font-mono font-semibold text-slate-100">
                    {formatTime(currentSessionRecord.markedAt)}
                  </span>
                </div>
                <div className="p-3 rounded-lg bg-slate-950 border border-slate-800">
                  <span className="text-slate-500 block">Attendance Status</span>
                  <span className="font-semibold text-emerald-400">
                    {currentSessionRecord.status}
                  </span>
                </div>
              </div>
            </div>
          )}

          {/* Step 4, 5, 6: Open/Reopen Camera after location selection & verification */}
          {selectedSession && selectedLocation && locationCheckCompleted && !markingResult && !isAlreadyMarkedForAction && (
            <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 shadow-xs">
              <LiveLivenessScanner
                session={locationSessionProxy}
                locationKey={selectedLocation.id}
                locationState={locationState}
                maxLocationAgeMs={maxLocationAgeMs}
                requestType={requestType}
                autoStart={true}
                onVerified={handleVerified}
                onStageChange={setCameraStage}
              />
            </div>
          )}
        </div>
      )}
    </div>
  );
};
