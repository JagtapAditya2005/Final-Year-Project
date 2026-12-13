/**
 * Shared GPS acquisition & Haversine geofencing utility.
 *
 * Uses `watchPosition` / `getCurrentPosition` with:
 *   { enableHighAccuracy: true, timeout: 30000, maximumAge: 30000 }
 * Validates epoch-ms timestamp freshness (0-30 seconds), rejects stale/future/invalid
 * timestamps, deduplicates repeated cached samples, and evaluates Haversine distance
 * against the session's permitted radius.
 */

export const DEFAULT_MAX_GPS_AGE_MS = 120000;
export const DEFAULT_GPS_TIMEOUT_MS = 15000;
export const DEFAULT_GPS_FALLBACK_DELAY_MS = 3500;
export const DEFAULT_MAX_FUTURE_SKEW_MS = 5000;
export const DEFAULT_GPS_SAMPLE_COUNT = 3;
export const DEFAULT_STABILITY_JUMP_METERS = 35;

let cachedValidGpsReading = null;

export function getCachedGpsReading(maxAgeMs = DEFAULT_MAX_GPS_AGE_MS, nowMs = Date.now()) {
  if (!cachedValidGpsReading) return null;
  if (!isGpsReadingFresh(cachedValidGpsReading.timestamp, maxAgeMs, nowMs)) {
    return null;
  }
  return cachedValidGpsReading;
}

export function setCachedGpsReading(reading) {
  if (reading && Number.isFinite(reading.latitude) && Number.isFinite(reading.longitude) && Number.isFinite(reading.timestamp)) {
    cachedValidGpsReading = reading;
  }
}

export function clearCachedGpsReading() {
  cachedValidGpsReading = null;
}

let globalRequestSeq = 0;

export function nextGpsRequestId() {
  globalRequestSeq += 1;
  return globalRequestSeq;
}

export const GPS_STATES = {
  IDLE: 'IDLE',
  ACQUIRING: 'ACQUIRING',
  VALIDATING: 'VALIDATING',
  ACCEPTED: 'ACCEPTED',
  STALE: 'STALE',
  OUTSIDE_GEOFENCE: 'OUTSIDE_GEOFENCE',
  ERROR: 'ERROR',
};

export function mapEvaluationToState(evaluation, { loading = false, validating = false, error = null } = {}) {
  if (error) return GPS_STATES.ERROR;
  if (loading) return GPS_STATES.ACQUIRING;
  if (validating) return GPS_STATES.VALIDATING;
  if (!evaluation || evaluation.status === 'NO_LOCATION') return GPS_STATES.IDLE;
  switch (evaluation.status) {
    case 'INSIDE':
      return GPS_STATES.ACCEPTED;
    case 'STALE':
      return GPS_STATES.STALE;
    case 'OUTSIDE':
      return GPS_STATES.OUTSIDE_GEOFENCE;
    case 'NO_SESSION':
      return GPS_STATES.VALIDATING;
    default:
      return GPS_STATES.IDLE;
  }
}

export function isSecureGeolocationContext() {
  if (typeof window === 'undefined') return true;
  return window.isSecureContext !== false;
}

export function getLocationAgeMs(timestampMs, nowMs = Date.now()) {
  const ts = Number(timestampMs);
  if (!Number.isFinite(ts) || ts <= 0) {
    return null;
  }
  return nowMs - ts;
}

export function isGpsReadingFresh(
  timestampMs,
  maxAgeMs = DEFAULT_MAX_GPS_AGE_MS,
  nowMs = Date.now()
) {
  const ageMs = getLocationAgeMs(timestampMs, nowMs);
  if (ageMs === null) return false;
  if (ageMs < -DEFAULT_MAX_FUTURE_SKEW_MS) return false;
  return ageMs <= maxAgeMs;
}

export function detectDeviceFormFactor() {
  if (typeof navigator === 'undefined') {
    return 'Unknown Browser';
  }
  const ua = navigator.userAgent || '';
  const isMobileUa = /Android|webOS|iPhone|iPad|iPod|BlackBerry|IEMobile|Opera Mini/i.test(ua);
  const maxTouch = typeof navigator.maxTouchPoints === 'number' ? navigator.maxTouchPoints : 0;
  if (isMobileUa || (maxTouch > 1 && /Macintosh|Linux arm/i.test(ua))) {
    return 'Mobile / Tablet Browser';
  }
  return 'Laptop / Desktop Browser';
}

export function inferLocationProvider() {
  return 'Browser Geolocation (OS provider not exposed by W3C API)';
}

export function isValidCoordinates(lat, lon) {
  return (
    Number.isFinite(lat) &&
    Number.isFinite(lon) &&
    lat >= -90 &&
    lat <= 90 &&
    lon >= -180 &&
    lon <= 180
  );
}

export function calculateHaversineMeters(lat1, lon1, lat2, lon2) {
  const phi1Deg = Number(lat1);
  const lam1Deg = Number(lon1);
  const phi2Deg = Number(lat2);
  const lam2Deg = Number(lon2);

  if (!isValidCoordinates(phi1Deg, lam1Deg) || !isValidCoordinates(phi2Deg, lam2Deg)) {
    return null;
  }

  const toRad = (v) => (v * Math.PI) / 180;
  const R = 6371000;
  const dLat = toRad(phi2Deg - phi1Deg);
  const dLon = toRad(lam2Deg - lam1Deg);
  const sinDLat = Math.sin(dLat / 2);
  const sinDLon = Math.sin(dLon / 2);
  const aRaw =
    sinDLat * sinDLat +
    Math.cos(toRad(phi1Deg)) * Math.cos(toRad(phi2Deg)) * sinDLon * sinDLon;
  const a = Math.min(1.0, Math.max(0.0, aRaw));
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return R * c;
}

/**
 * Single shared geofence evaluation used by all frontend pages/components.
 */
export function evaluateGeofenceStatus({
  coords,
  session,
  maxLocationAgeMs = DEFAULT_MAX_GPS_AGE_MS,
  nowMs = Date.now(),
}) {
  if (!coords || !isValidCoordinates(Number(coords.latitude), Number(coords.longitude))) {
    return {
      status: 'NO_LOCATION',
      verified: false,
      distanceMeters: null,
      isFresh: false,
      ageSeconds: null,
      reason: 'Waiting for valid GPS coordinates.',
    };
  }

  const ageMs = getLocationAgeMs(coords.timestamp, nowMs);
  const ageSeconds = ageMs !== null ? Math.max(0, Math.round(ageMs / 1000)) : null;
  const isFresh = isGpsReadingFresh(coords.timestamp, maxLocationAgeMs, nowMs);
  const remainingValiditySeconds =
    ageMs !== null && isFresh ? Math.max(0, Math.round((maxLocationAgeMs - ageMs) / 1000)) : 0;

  const hasSessionCenter =
    session &&
    session.centerLatitude != null &&
    session.centerLongitude != null &&
    session.permittedRadiusMeters != null;

  const distanceMeters = hasSessionCenter
    ? calculateHaversineMeters(
        coords.latitude,
        coords.longitude,
        session.centerLatitude,
        session.centerLongitude
      )
    : null;

  const radius = hasSessionCenter ? Number(session.permittedRadiusMeters) : null;

  if (!isFresh) {
    return {
      status: 'STALE',
      locationStatus: 'expired',
      verified: false,
      distanceMeters,
      isFresh: false,
      ageSeconds,
      remainingValiditySeconds: 0,
      reason: `GPS reading expired (${ageSeconds ?? '?'}s old, max ${Math.round(maxLocationAgeMs / 1000)}s). Please refresh location.`,
    };
  }

  if (!hasSessionCenter || distanceMeters === null || !Number.isFinite(radius) || radius <= 0) {
    return {
      status: 'NO_SESSION',
      locationStatus: 'available',
      verified: false,
      distanceMeters,
      isFresh: true,
      ageSeconds,
      remainingValiditySeconds,
      reason: 'Select a valid registered location.',
    };
  }

  if (distanceMeters <= radius) {
    return {
      status: 'INSIDE',
      locationStatus: 'available',
      verified: true,
      distanceMeters,
      isFresh: true,
      ageSeconds,
      remainingValiditySeconds,
      reason: 'Within allowed radius',
    };
  }

  return {
    status: 'OUTSIDE',
    locationStatus: 'available',
    verified: false,
    distanceMeters,
    isFresh: true,
    ageSeconds,
    remainingValiditySeconds,
    reason: 'Outside allowed radius',
  };
}

function formatGeolocationError(err, timeoutMs = DEFAULT_GPS_TIMEOUT_MS) {
  if (!err) {
    return new Error('Unable to acquire GPS coordinates.');
  }
  const code = err.code;
  if (code === 1) {
    const error = new Error(
      'Location permission denied. Allow browser location access in your site settings and click Refresh GPS.'
    );
    error.code = 'PERMISSION_DENIED';
    return error;
  }
  if (code === 2) {
    const error = new Error(
      'GPS signal unavailable. Ensure device Location / GPS is enabled, move to an open area, and retry.'
    );
    error.code = 'POSITION_UNAVAILABLE';
    return error;
  }
  if (code === 3) {
    const timeoutSec = Math.max(1, Math.round(timeoutMs / 1000));
    const error = new Error(
      `Location request timed out after ${timeoutSec} seconds. Enable Precise Location or move near a window and retry.`
    );
    error.code = 'TIMEOUT';
    return error;
  }
  const error = new Error(err.message || 'Unable to acquire GPS coordinates.');
  error.code = err.code || 'GPS_ERROR';
  return error;
}

export function normalizePosition(
  position,
  maxStaleMs = DEFAULT_MAX_GPS_AGE_MS,
  nowMs = Date.now(),
  minTimestampMs = null
) {
  if (!position || !position.coords) {
    return { valid: false, reason: 'INVALID_POSITION' };
  }
  const { latitude, longitude } = position.coords;
  if (!isValidCoordinates(latitude, longitude)) {
    return { valid: false, reason: 'INVALID_COORDS' };
  }

  const rawTs = Number(position.timestamp);
  if (!Number.isFinite(rawTs) || rawTs <= 0) {
    return { valid: false, reason: 'INVALID_TIMESTAMP' };
  }

  if (minTimestampMs != null && Number.isFinite(minTimestampMs) && rawTs <= minTimestampMs) {
    return { valid: false, reason: 'CACHED_DUPLICATE', timestamp: rawTs };
  }

  const ageMs = nowMs - rawTs;
  if (ageMs < -DEFAULT_MAX_FUTURE_SKEW_MS) {
    return { valid: false, reason: 'FUTURE_TIMESTAMP', ageMs };
  }
  if (ageMs > maxStaleMs) {
    return { valid: false, reason: 'STALE_TIMESTAMP', ageMs };
  }

  return {
    valid: true,
    reading: {
      latitude,
      longitude,
      timestamp: rawTs,
      capturedAtIso: new Date(rawTs).toISOString(),
    },
  };
}

/**
 * Starts a cancellable multi-reading GPS acquisition session.
 *
 * @param {object} options
 * @returns {{ requestId: number, promise: Promise<object>, cancel: () => void }}
 */
export function acquireBestGpsReading(options = {}) {
  const {
    requestId = nextGpsRequestId(),
    minReadings = 1,
    maxReadings = DEFAULT_GPS_SAMPLE_COUNT,
    maxWindowMs = DEFAULT_GPS_TIMEOUT_MS,
    idleSettleMs = 800,
    maxStaleMs = DEFAULT_MAX_GPS_AGE_MS,
    singleShotTimeoutMs = DEFAULT_GPS_TIMEOUT_MS,
    stabilityJumpMeters = DEFAULT_STABILITY_JUMP_METERS,
    minTimestampMs = null,
    forceFresh = false,
    useCache = false,
    onProgress,
    onRawCallback,
    watchPositionFn,
    getCurrentPositionFn,
  } = options;

  const effectiveMinReadings = Math.max(1, Math.min(minReadings, maxReadings));

  const geo = typeof navigator !== 'undefined' ? navigator.geolocation : null;
  const watchFn =
    watchPositionFn !== undefined
      ? watchPositionFn
      : geo && typeof geo.watchPosition === 'function'
        ? geo.watchPosition.bind(geo)
        : null;
  const getCurrentFn =
    getCurrentPositionFn !== undefined
      ? getCurrentPositionFn
      : geo && typeof geo.getCurrentPosition === 'function'
        ? geo.getCurrentPosition.bind(geo)
        : null;
  const clearWatchFn =
    geo && typeof geo.clearWatch === 'function' ? geo.clearWatch.bind(geo) : () => {};

  let watchId = null;
  let windowTimer = null;
  let fallbackTimer = null;
  let idleTimer = null;
  let settled = false;
  let cancelled = false;

  const cleanup = () => {
    if (fallbackTimer !== null) {
      clearTimeout(fallbackTimer);
      fallbackTimer = null;
    }
    if (idleTimer !== null) {
      clearTimeout(idleTimer);
      idleTimer = null;
    }
    if (windowTimer !== null) {
      clearTimeout(windowTimer);
      windowTimer = null;
    }
    if (watchId !== null) {
      try {
        clearWatchFn(watchId);
      } catch {
        // Ignore cleanup errors on mocked geolocation objects.
      }
      watchId = null;
    }
  };

  let rejectOuter = null;

  const promise = new Promise((resolve, reject) => {
    rejectOuter = reject;

    if (useCache && !forceFresh) {
      const cached = getCachedGpsReading(maxStaleMs);
      if (cached) {
        settled = true;
        resolve({
          ...cached,
          requestId,
          readingsCount: 1,
          acceptedCount: 1,
          staleCount: 0,
          duplicateCount: 0,
          invalidCount: 0,
          jumpCount: 0,
          totalRejectedCount: 0,
          maxJumpMeters: 0,
          isStable: true,
          deviceClass: detectDeviceFormFactor(),
          locationProvider: inferLocationProvider(),
          selectionReason: 'CACHED_WITHIN_120S',
        });
        return;
      }
    }

    if (!isSecureGeolocationContext()) {
      const err = new Error(
        'Geolocation requires a secure HTTPS or localhost context. Open BioFence over HTTPS.'
      );
      err.code = 'INSECURE_CONTEXT';
      settled = true;
      reject(err);
      return;
    }

    if (!watchFn && !getCurrentFn) {
      const err = new Error('Geolocation is not supported by your browser.');
      err.code = 'UNSUPPORTED';
      settled = true;
      reject(err);
      return;
    }

    let readingsCount = 0;
    let staleCount = 0;
    let duplicateCount = 0;
    let invalidCount = 0;
    let jumpCount = 0;
    let maxJumpMeters = 0;
    let lastValidReading = null;
    let latestReading = null;
    let lastError = null;
    const seenKeys = new Set();

    const finishSuccess = (reading, reason) => {
      if (settled || cancelled) return;
      settled = true;
      cleanup();
      setCachedGpsReading(reading);
      const totalRejectedCount = staleCount + duplicateCount + invalidCount + jumpCount;
      resolve({
        ...reading,
        requestId,
        readingsCount,
        acceptedCount: readingsCount,
        staleCount,
        duplicateCount,
        invalidCount,
        jumpCount,
        totalRejectedCount,
        maxJumpMeters: Math.round(maxJumpMeters * 10) / 10,
        isStable: maxJumpMeters <= stabilityJumpMeters,
        deviceClass: detectDeviceFormFactor(),
        locationProvider: inferLocationProvider(),
        selectionReason: reason,
      });
    };

    const finishFailure = (error) => {
      if (settled || cancelled) return;
      settled = true;
      cleanup();
      reject(error);
    };

    const logCallback = (position) => {
      const callbackTime = Date.now();
      const posTs = Number(position?.timestamp);
      const entry = {
        requestId,
        positionTimestamp: Number.isFinite(posTs) ? posTs : null,
        latitude: position?.coords?.latitude ?? null,
        longitude: position?.coords?.longitude ?? null,
        callbackTime,
        ageMs: Number.isFinite(posTs) && posTs > 0 ? callbackTime - posTs : null,
      };
      if (typeof onRawCallback === 'function') {
        onRawCallback(entry);
      }
      if (typeof import.meta !== 'undefined' && import.meta.env?.DEV) {
        console.debug('[BioFence GPS Callback]', entry);
      }
    };

    const handleSample = (position) => {
      if (settled || cancelled) return;
      logCallback(position);
      const check = normalizePosition(position, maxStaleMs, Date.now(), minTimestampMs);
      if (!check.valid) {
        if (check.reason === 'STALE_TIMESTAMP' || check.reason === 'FUTURE_TIMESTAMP') {
          staleCount += 1;
          if (typeof onProgress === 'function') {
            onProgress({
              statusText: `Discarded ${check.reason === 'FUTURE_TIMESTAMP' ? 'future' : 'stale'} GPS fix (${Math.round(Math.abs(check.ageMs || 0) / 1000)}s). Acquiring fresh GPS...`,
              readingsCount,
              staleCount,
              duplicateCount,
            });
          }
        } else if (check.reason === 'CACHED_DUPLICATE') {
          duplicateCount += 1;
          if (typeof onProgress === 'function') {
            onProgress({
              statusText: 'Ignored cached previous GPS fix. Waiting for a newer reading...',
              readingsCount,
              staleCount,
              duplicateCount,
            });
          }
        } else {
          invalidCount += 1;
        }
        return;
      }

      const reading = check.reading;
      const dedupKey = `${reading.latitude.toFixed(7)}:${reading.longitude.toFixed(7)}:${reading.timestamp}`;
      if (
        seenKeys.has(dedupKey) ||
        (lastValidReading &&
          reading.timestamp <= lastValidReading.timestamp &&
          reading.latitude === lastValidReading.latitude &&
          reading.longitude === lastValidReading.longitude)
      ) {
        duplicateCount += 1;
        return;
      }
      seenKeys.add(dedupKey);

      if (lastValidReading) {
        const jump = calculateHaversineMeters(
          lastValidReading.latitude,
          lastValidReading.longitude,
          reading.latitude,
          reading.longitude
        );
        if (jump !== null && jump > maxJumpMeters) {
          maxJumpMeters = jump;
        }
        if (jump !== null && jump > stabilityJumpMeters) {
          jumpCount += 1;
        }
      }
      lastValidReading = reading;
      latestReading = reading;
      readingsCount += 1;

      if (typeof onProgress === 'function') {
        onProgress({
          statusText: `Acquiring GPS... (${readingsCount}/${maxReadings} samples)`,
          readingsCount,
          staleCount,
          duplicateCount,
          reading: latestReading,
        });
      }

      if (readingsCount >= effectiveMinReadings && maxJumpMeters <= stabilityJumpMeters) {
        finishSuccess(latestReading, 'MULTI_READING_STABLE');
        return;
      }

      if (readingsCount >= maxReadings) {
        finishSuccess(latestReading, 'MAX_READINGS_SELECTED');
        return;
      }

      if (idleTimer !== null) {
        clearTimeout(idleTimer);
      }
      if (readingsCount >= effectiveMinReadings) {
        idleTimer = setTimeout(() => {
          if (!settled && !cancelled && latestReading) {
            finishSuccess(latestReading, 'SETTLE_IDLE_SELECTED');
          }
        }, idleSettleMs);
      }
    };

    let fallbackTriggered = false;
    const windowStartedAtMs = Date.now();

    const triggerBalancedFallback = (reasonLabel = 'Switching to network-assisted GPS fix...') => {
      if (settled || cancelled || fallbackTriggered || latestReading || !getCurrentFn) {
        return;
      }
      fallbackTriggered = true;
      const elapsed = Date.now() - windowStartedAtMs;
      const remainingTimeoutMs = Math.max(2500, maxWindowMs - elapsed);
      if (typeof onProgress === 'function') {
        onProgress({
          statusText: reasonLabel,
          readingsCount,
          staleCount,
          duplicateCount,
        });
      }
      getCurrentFn(
        handleSample,
        (fallbackErr) => {
          if (settled || cancelled) return;
          lastError = formatGeolocationError(fallbackErr, remainingTimeoutMs);
          if (fallbackErr && fallbackErr.code === 1) {
            finishFailure(lastError);
          } else if (!watchFn && !latestReading) {
            finishFailure(lastError);
          }
        },
        {
          enableHighAccuracy: false,
          timeout: remainingTimeoutMs,
          maximumAge: forceFresh ? 0 : maxStaleMs,
        }
      );
    };

    const handleError = (err) => {
      if (settled || cancelled) return;
      lastError = formatGeolocationError(err, singleShotTimeoutMs);
      if (err && err.code === 1) {
        finishFailure(lastError);
        return;
      }
      if ((err?.code === 2 || err?.code === 3) && getCurrentFn && !fallbackTriggered && !latestReading) {
        triggerBalancedFallback('High-accuracy GPS slow indoors; checking fused device location...');
        return;
      }
      if (!watchFn && !latestReading) {
        finishFailure(lastError);
      }
    };

    const geoOptions = {
      enableHighAccuracy: true,
      timeout: singleShotTimeoutMs,
      maximumAge: forceFresh ? 0 : maxStaleMs,
    };

    if (typeof onProgress === 'function') {
      onProgress({
        statusText: 'Initializing GPS... waiting for fresh fix',
        readingsCount: 0,
        staleCount: 0,
        duplicateCount: 0,
      });
    }

    if (watchFn) {
      if (getCurrentFn && maxWindowMs > DEFAULT_GPS_FALLBACK_DELAY_MS) {
        fallbackTimer = setTimeout(() => {
          triggerBalancedFallback('High-accuracy GPS slow indoors; trying balanced location...');
        }, DEFAULT_GPS_FALLBACK_DELAY_MS);
      }

      windowTimer = setTimeout(() => {
        if (settled || cancelled) return;
        if (latestReading) {
          finishSuccess(latestReading, 'WINDOW_TIMEOUT_SELECTED');
        } else if (duplicateCount > 0) {
          const dupErr = new Error(
            'Browser returned only the previous cached GPS reading. Move to an open area or wait a few seconds and click Refresh GPS.'
          );
          dupErr.code = 'CACHED_GPS';
          finishFailure(dupErr);
        } else if (staleCount > 0) {
          const staleErr = new Error(
            'Only stale cached GPS coordinates were returned. Move to an open area and click Refresh GPS.'
          );
          staleErr.code = 'STALE_GPS';
          finishFailure(staleErr);
        } else if (lastError) {
          finishFailure(lastError);
        } else {
          const timeoutErr = new Error(
            'GPS acquisition timed out before a valid fix arrived. Move to an open area and click Refresh GPS.'
          );
          timeoutErr.code = 'TIMEOUT';
          finishFailure(timeoutErr);
        }
      }, maxWindowMs);

      const returnedId = watchFn(handleSample, handleError, geoOptions);
      if (settled || cancelled) {
        if (returnedId !== undefined && returnedId !== null) {
          try {
            clearWatchFn(returnedId);
          } catch {
            // Ignore cleanup errors on mocked geolocation objects.
          }
        }
      } else {
        watchId = returnedId;
      }
      return;
    }

    getCurrentFn(
      (pos) => {
        logCallback(pos);
        const check = normalizePosition(pos, maxStaleMs, Date.now(), minTimestampMs);
        if (!check.valid) {
          if (check.reason === 'CACHED_DUPLICATE') {
            duplicateCount += 1;
            const dupErr = new Error(
              'Browser returned the previous cached GPS reading. Wait a moment and click Refresh GPS.'
            );
            dupErr.code = 'CACHED_GPS';
            finishFailure(dupErr);
            return;
          }
          if (check.reason === 'STALE_TIMESTAMP' || check.reason === 'FUTURE_TIMESTAMP') {
            const staleErr = new Error(
              'Stale cached GPS coordinates rejected. Click Refresh GPS for a fresh fix.'
            );
            staleErr.code = 'STALE_GPS';
            finishFailure(staleErr);
            return;
          }
          finishFailure(new Error('Invalid GPS reading or timestamp returned by browser.'));
          return;
        }
        readingsCount = 1;
        latestReading = check.reading;
        finishSuccess(latestReading, 'SINGLE_SHOT_FALLBACK');
      },
      (err) => {
        if (settled || cancelled) return;
        if (err && (err.code === 2 || err.code === 3) && !fallbackTriggered) {
          triggerBalancedFallback('Retrying with balanced device location...');
          return;
        }
        handleError(err);
      },
      geoOptions
    );
  });

  const cancel = () => {
    if (settled || cancelled) return;
    cancelled = true;
    cleanup();
    if (rejectOuter) {
      const cancelErr = new Error('GPS acquisition cancelled.');
      cancelErr.code = 'CANCELLED';
      rejectOuter(cancelErr);
    }
  };

  return { requestId, promise, cancel };
}
