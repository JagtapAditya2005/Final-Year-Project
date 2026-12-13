import React from 'react';
import {
  Navigation,
  CheckCircle2,
  AlertOctagon,
  RotateCw,
  Compass,
  AlertTriangle,
  Activity,
} from 'lucide-react';
import {
  calculateHaversineMeters,
  detectDeviceFormFactor,
  inferLocationProvider,
  GPS_STATES,
  DEFAULT_MAX_GPS_AGE_MS,
  DEFAULT_GPS_TIMEOUT_MS,
  DEFAULT_GPS_SAMPLE_COUNT,
  DEFAULT_STABILITY_JUMP_METERS,
} from '../utils/geolocation';
import { useGeofenceLocation } from '../hooks/useGeofenceLocation';

export const calculateDistance = (lat1, lon1, lat2, lon2) => {
  if (lat1 == null || lon1 == null || lat2 == null || lon2 == null) return null;
  return calculateHaversineMeters(lat1, lon1, lat2, lon2);
};

export const GeoLocationTracker = ({
  session,
  locationState,
  maxLocationAgeMs = DEFAULT_MAX_GPS_AGE_MS,
  gpsTimeoutMs = DEFAULT_GPS_TIMEOUT_MS,
  gpsSampleCount = DEFAULT_GPS_SAMPLE_COUNT,
  stabilityJumpMeters = DEFAULT_STABILITY_JUMP_METERS,
  onLocationChange,
  onLocationUpdate,
}) => {
  const internalState = useGeofenceLocation({
    session,
    maxLocationAgeMs,
    gpsTimeoutMs,
    gpsSampleCount,
    stabilityJumpMeters,
    autoAcquire: !locationState,
    onLocationChange: onLocationChange || onLocationUpdate,
  });

  const active = locationState || internalState;
  const {
    state: gpsState,
    coords,
    loading,
    error,
    errorCode,
    statusText,
    readingStats,
    requestId,
    evaluation,
    refreshLocation,
  } = active;

  const effectiveMaxAgeMs = active.maxLocationAgeMs ?? maxLocationAgeMs;

  const {
    status: geoStatus,
    verified: isLocationVerified,
    distanceMeters,
    isFresh,
    ageSeconds,
  } = evaluation;

  const renderStatusBadge = () => {
    if (gpsState === GPS_STATES.ACCEPTED || geoStatus === 'INSIDE') {
      return (
        <span className="inline-flex items-center gap-1.5 text-xs font-medium bg-emerald-500/20 border border-emerald-500/30 text-emerald-700 dark:text-emerald-300 px-2.5 py-1 rounded-full">
          <CheckCircle2 size={14} /> Location inside campus
        </span>
      );
    }
    if (gpsState === GPS_STATES.STALE || geoStatus === 'STALE') {
      return (
        <span className="inline-flex items-center gap-1.5 text-xs font-medium bg-amber-500/20 border border-amber-500/30 text-amber-800 dark:text-amber-300 px-2.5 py-1 rounded-full">
          <AlertTriangle size={14} /> GPS Location is stale
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1.5 text-xs font-medium bg-red-500/20 border border-red-500/30 text-red-700 dark:text-red-300 px-2.5 py-1 rounded-full">
        <AlertOctagon size={14} /> Location outside campus
      </span>
    );
  };

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 flex flex-col justify-between">
      <div>
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center gap-2">
            <Navigation size={18} className="text-blue-500" />
            <h3 className="text-sm font-semibold text-slate-100">Geofence Perimeter</h3>
          </div>

          <button
            type="button"
            onClick={refreshLocation}
            disabled={loading}
            className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium text-slate-300 hover:text-slate-100 bg-slate-800 hover:bg-slate-700 border border-slate-700 rounded-md transition-colors cursor-pointer disabled:opacity-50"
          >
            <RotateCw size={13} className={loading ? 'animate-spin' : ''} />
            <span>Refresh GPS</span>
          </button>
        </div>

        {loading ? (
          <div className="py-10 flex flex-col items-center justify-center text-center">
            <Compass size={28} className="animate-spin text-blue-500 mb-2" />
            <p className="text-xs font-semibold text-slate-200">Acquiring location...</p>
            <p className="text-[11px] text-slate-400 mt-1 max-w-xs">{statusText}</p>
          </div>
        ) : error ? (
          <div className="space-y-3">
            <div className="p-3 bg-red-500/10 border border-red-500/20 rounded-md text-xs text-red-500 flex items-start gap-2">
              <AlertOctagon size={16} className="shrink-0 mt-0.5" />
              <div>
                <p className="font-medium">
                  {errorCode === 'PERMISSION_DENIED' ? 'GPS Permission Denied' : 'GPS Unavailable'}
                </p>
                <p className="mt-0.5">{error}</p>
              </div>
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            <div className="grid grid-cols-2 gap-2">
              <div className="bg-slate-950 p-2.5 rounded-md border border-slate-800">
                <span className="text-[10px] font-medium text-slate-400 uppercase tracking-wider block">
                  Latitude
                </span>
                <span className="font-mono text-xs font-semibold text-slate-200 mt-0.5 block truncate">
                  {coords?.latitude.toFixed(6)}°
                </span>
              </div>

              <div className="bg-slate-950 p-2.5 rounded-md border border-slate-800">
                <span className="text-[10px] font-medium text-slate-400 uppercase tracking-wider block">
                  Longitude
                </span>
                <span className="font-mono text-xs font-semibold text-slate-200 mt-0.5 block truncate">
                  {coords?.longitude.toFixed(6)}°
                </span>
              </div>
            </div>

            {!isFresh && coords?.timestamp && (
              <div
                role="alert"
                className="p-2.5 bg-amber-50 dark:bg-amber-950/30 border border-amber-300 dark:border-amber-700 rounded-md text-xs text-amber-900 dark:text-amber-200 flex items-center justify-between gap-2"
              >
                <span>
                  GPS Location is stale. Please refresh GPS. ({ageSeconds}s old &gt; {Math.round(effectiveMaxAgeMs / 1000)}s).
                </span>
                <button
                  type="button"
                  onClick={refreshLocation}
                  className="font-semibold underline shrink-0"
                >
                  Refresh GPS
                </button>
              </div>
            )}

            {session ? (
              <div
                className={`p-3 rounded-md border flex flex-wrap items-center justify-between gap-2 sm:gap-3 ${
                  isLocationVerified
                    ? 'bg-emerald-500/10 border-emerald-500/20 text-emerald-600 dark:text-emerald-400'
                    : !isFresh
                      ? 'bg-amber-500/10 border-amber-500/20 text-amber-600 dark:text-amber-400'
                      : 'bg-red-500/10 border-red-500/20 text-red-600 dark:text-red-400'
                }`}
              >
                <div>
                  <div className="text-[10px] uppercase font-semibold tracking-wider text-slate-400">
                    Distance to Center
                  </div>
                  <div className="flex items-baseline gap-1.5 mt-0.5">
                    <span className="font-mono text-xl font-bold">
                      {distanceMeters !== null ? distanceMeters.toFixed(1) : '--'}m
                    </span>
                    <span className="text-xs text-slate-400">
                      / {session.permittedRadiusMeters}m permitted
                    </span>
                  </div>
                </div>

                <div>{renderStatusBadge()}</div>
              </div>
            ) : (
              <div className="p-3 bg-slate-950 border border-slate-800 rounded-md text-center text-xs text-slate-400">
                Choose an active session to test geofencing perimeter
              </div>
            )}

            <div
              data-testid="gps-diagnostics"
              className="p-2.5 bg-slate-950 border border-slate-800 rounded-md text-[11px] text-slate-400 space-y-1"
            >
              <div className="flex items-center justify-between gap-1.5 font-semibold text-slate-300">
                <span className="flex items-center gap-1.5">
                  <Activity size={12} className="text-blue-400" />
                  <span>Location Diagnostics</span>
                </span>
                <span className="font-mono text-[10px] text-slate-400">
                  State: {gpsState}{requestId ? ` • Req #${requestId}` : ''}
                </span>
              </div>
              <div className="flex justify-between gap-2">
                <span>Reading Age:</span>
                <span className="font-mono text-slate-300 text-right">
                  {coords?.timestamp ? new Date(coords.timestamp).toLocaleTimeString() : '--'}
                  {ageSeconds != null ? ` (${ageSeconds}s ago • ${isFresh ? 'Fresh' : 'Stale'})` : ''}
                </span>
              </div>
              <div className="flex items-start justify-between gap-2">
                <span className="shrink-0">Device / Provider:</span>
                <span className="text-slate-300 text-right truncate min-w-0 flex-1 max-w-[180px] sm:max-w-[230px]">
                  {readingStats?.deviceClass || detectDeviceFormFactor()} •{' '}
                  {readingStats?.locationProvider || inferLocationProvider()}
                </span>
              </div>
              <div className="flex justify-between gap-2">
                <span>Samples:</span>
                <span className="font-mono text-slate-300 text-right">
                  {readingStats?.acceptedCount ?? readingStats?.readingsCount ?? 1} accepted
                  {readingStats?.totalRejectedCount ? ` / ${readingStats.totalRejectedCount} rejected` : ''}
                </span>
              </div>
            </div>
          </div>
        )}
      </div>

      <div className="mt-4 pt-3 border-t border-slate-800/80 text-[11px] text-slate-500 flex items-center justify-between gap-2 flex-wrap">
        <span>
          Haversine GPS Engine
          {readingStats?.readingsCount ? ` • ${readingStats.readingsCount} fix${readingStats.readingsCount > 1 ? 'es' : ''}` : ''}
        </span>
        <span>Geofence Radius Validation</span>
      </div>
    </div>
  );
};
