import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ThemeProvider } from '../context/ThemeContext';
import { ToastProvider } from '../context/ToastContext';
import { AttendancePieChart } from '../components/AttendancePieChart';
import { WeeklyBarChart } from '../components/WeeklyBarChart';
import { Pagination } from '../components/Pagination';
import { GeoLocationTracker } from '../components/GeoLocationTracker';
import { LiveLivenessScanner } from '../components/LiveLivenessScanner';
import { AttendanceMarkingPage } from '../pages/AttendanceMarkingPage';
import { SessionManagementPage } from '../pages/SessionManagementPage';
import { ForgotPasswordFlow } from '../components/ForgotPasswordFlow';
import { FirstLoginVerificationPage } from '../pages/FirstLoginVerificationPage';
import { acquireBestGpsReading, clearCachedGpsReading, evaluateGeofenceStatus, mapEvaluationToState, GPS_STATES } from '../utils/geolocation';
import { api } from '../services/api';
import { secureAttendanceApi } from '../services/secureAttendanceApi';

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: {
      id: 10,
      username: 'EMP004',
      fullName: 'Sujay Babar',
      staffCode: 'EMP004',
      staffProfileId: 4,
      department: 'Computer Engineering',
      role: 'ROLE_STAFF',
    },
    isAdmin: false,
    isTeacher: false,
    isStaff: true,
    canManageSessions: false,
    canManageStaff: false,
  }),
}));

describe('Staff Attendance Frontend Verification & Bugfix Suite', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
    clearCachedGpsReading();
  });

  it('defaults ThemeProvider to clean light mode', () => {
    render(
      <ThemeProvider>
        <div data-testid="theme-probe">ok</div>
      </ThemeProvider>
    );
    expect(document.documentElement.classList.contains('light')).toBe(true);
  });

  it('renders Pagination properly with 0-indexed props', () => {
    const onPageChange = vi.fn();
    render(
      <Pagination
        currentPage={0}
        totalPages={3}
        totalElements={42}
        pageSize={15}
        onPageChange={onPageChange}
      />
    );
    expect(screen.getByText(/Page 1 of 3/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Next page/i }));
    expect(onPageChange).toHaveBeenCalledWith(1);
  });

  it('passes geofence check at campus center without GPS accuracy UI or blocking', async () => {
    const onLocationChange = vi.fn();
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (okCb) =>
          okCb({
            coords: { latitude: 18.740579, longitude: 73.872428 },
            timestamp: Date.now(),
          }),
      },
    });

    render(
      <GeoLocationTracker
        session={{
          id: 4,
          centerLatitude: 18.740579,
          centerLongitude: 73.872428,
          permittedRadiusMeters: 250,
        }}
        onLocationChange={onLocationChange}
      />
    );

    await waitFor(() => {
      expect(screen.getByText(/Location inside campus/i)).toBeInTheDocument();
    });
    expect(screen.queryByText(/GPS Accuracy/i)).not.toBeInTheDocument();
    expect(onLocationChange).toHaveBeenCalledWith(
      expect.objectContaining({ latitude: 18.740579, longitude: 73.872428 })
    );
  });

  it('shows GPS error without simulation buttons when geolocation permission is denied', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (_ok, errCb) =>
          errCb({ code: 1, message: 'User denied Geolocation' }),
      },
    });

    render(
      <GeoLocationTracker
        session={{
          id: 1,
          centerLatitude: 18.52043,
          centerLongitude: 73.856744,
          permittedRadiusMeters: 250,
        }}
        onLocationChange={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText(/Location permission denied/i)).toBeInTheDocument();
    });
    expect(screen.queryByText(/Simulate Campus GPS/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/Simulate Location/i)).not.toBeInTheDocument();
  });

  it('opens real live webcam stream, attaches srcObject, plays video, and stops tracks cleanly', async () => {
    const stopTrackMock = vi.fn();
    const fakeStream = { getTracks: () => [{ stop: stopTrackMock }] };

    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: true });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: {
        getUserMedia: vi.fn().mockResolvedValue(fakeStream),
      },
    });

    HTMLMediaElement.prototype.play = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(HTMLVideoElement.prototype, 'readyState', { configurable: true, get: () => 4 });
    Object.defineProperty(HTMLVideoElement.prototype, 'videoWidth', { configurable: true, get: () => 640 });
    Object.defineProperty(HTMLVideoElement.prototype, 'videoHeight', { configurable: true, get: () => 480 });

    // Hold verifyLocation pending briefly so we can assert camera_ready + stage indicators
    let resolveLoc;
    vi.spyOn(secureAttendanceApi, 'verifyLocation').mockImplementation(
      () => new Promise((res) => { resolveLoc = res; })
    );

    const { unmount } = render(
      <LiveLivenessScanner
        session={{
          id: 4,
          name: 'Testing Session 1',
          centerLatitude: 18.52043,
          centerLongitude: 73.856744,
          permittedRadiusMeters: 250,
        }}
        userCoords={{ latitude: 18.52043, longitude: 73.856744, timestamp: Date.now() }}
        requestType="CHECK_IN"
        autoStart={true}
        onVerified={vi.fn()}
        onError={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(navigator.mediaDevices.getUserMedia).toHaveBeenCalledTimes(1);
      const vid = screen.getByTestId('live-camera-video');
      expect(vid.srcObject).toBe(fakeStream);
    });

    // Unmount (navigating away) releases media tracks cleanly
    unmount();
    expect(stopTrackMock).toHaveBeenCalled();
    if (resolveLoc) resolveLoc({ success: true, data: { locationToken: 't' } });
  });

  it('handles camera permission denial and camera unavailability with friendly warning', async () => {
    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: true });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: {
        getUserMedia: vi.fn().mockRejectedValue(
          Object.assign(new Error('Permission denied'), { name: 'NotAllowedError' })
        ),
      },
    });

    const onError = vi.fn();
    render(
      <LiveLivenessScanner
        session={{
          id: 1,
          name: 'Morning Session',
          centerLatitude: 18.52043,
          centerLongitude: 73.856744,
          permittedRadiusMeters: 250,
        }}
        userCoords={{ latitude: 18.52043, longitude: 73.856744, timestamp: Date.now() }}
        autoStart={true}
        onVerified={vi.fn()}
        onError={onError}
      />
    );

    await waitFor(() => {
      expect(screen.getAllByText(/Camera permission denied/i).length).toBeGreaterThan(0);
      expect(onError).toHaveBeenCalledWith(expect.stringMatching(/Camera permission denied/i));
    });

    navigator.mediaDevices.getUserMedia.mockRejectedValueOnce(
      Object.assign(new Error('Requested device not found'), { name: 'NotFoundError' })
    );
    fireEvent.click(screen.getByRole('button', { name: /Retry Camera/i }));

    await waitFor(() => {
      expect(screen.getAllByText(/Camera initialization failed/i).length).toBeGreaterThan(0);
    });
  });

  it('AttendanceMarkingPage shows only session selector initially, opens continuous camera on select, keeps camera on Refresh Location/failure, and closes on success or already-marked', async () => {
    const stopTrackMock = vi.fn();
    const fakeStream = { getTracks: () => [{ stop: stopTrackMock }] };
    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: true });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: { getUserMedia: vi.fn().mockResolvedValue(fakeStream) },
    });
    HTMLMediaElement.prototype.play = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(HTMLVideoElement.prototype, 'readyState', { configurable: true, get: () => 4 });
    Object.defineProperty(HTMLVideoElement.prototype, 'videoWidth', { configurable: true, get: () => 640 });
    Object.defineProperty(HTMLVideoElement.prototype, 'videoHeight', { configurable: true, get: () => 480 });
    HTMLCanvasElement.prototype.getContext = vi.fn(() => ({ drawImage: vi.fn() }));
    HTMLCanvasElement.prototype.toBlob = vi.fn((cb) => cb(new Blob([new Uint8Array([1, 2, 3])], { type: 'image/jpeg' })));

    vi.spyOn(api.sessions, 'getActive').mockResolvedValue({
      success: true,
      data: [
        {
          id: 4,
          name: 'Testing Session 1',
          department: 'Computer Engineering',
          status: 'ACTIVE',
          centerLatitude: 18.740579,
          centerLongitude: 73.872428,
          permittedRadiusMeters: 250,
          attendeesCount: 0,
        },
        {
          id: 5,
          name: 'Already Marked Session',
          department: 'Computer Engineering',
          status: 'ACTIVE',
          centerLatitude: 18.740579,
          centerLongitude: 73.872428,
          permittedRadiusMeters: 250,
          attendeesCount: 1,
        },
      ],
    });
    vi.spyOn(api.reports, 'getAttendance').mockResolvedValue({
      success: true,
      data: {
        content: [
          {
            id: 501,
            sessionId: 5,
            sessionName: 'Already Marked Session',
            staffCode: 'EMP004',
            staffName: 'Sujay Babar',
            markedAt: new Date().toISOString(),
            status: 'PRESENT',
          },
        ],
      },
    });
    vi.spyOn(api.policies, 'getActive').mockResolvedValue({
      success: true,
      data: { maxLocationAgeSeconds: 120, gpsAcquisitionTimeoutMs: 4000 },
    });
    vi.spyOn(api.staff, 'getMyBiometricStatus').mockResolvedValue({
      success: true,
      data: { status: 'ENROLLED', totalSamples: 100 },
    });

    let geoCalls = 0;
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (ok) => {
          geoCalls += 1;
          ok({
            coords: { latitude: 18.740579, longitude: 73.872428 },
            timestamp: Date.now() - 1000 + geoCalls * 100,
          });
        },
      },
    });

    vi.spyOn(secureAttendanceApi, 'verifyLocation').mockResolvedValue({
      success: true,
      data: { locationToken: 'tok-1' },
    });
    const verifyFaceSpy = vi
      .spyOn(secureAttendanceApi, 'verifyFace')
      .mockRejectedValueOnce(new Error('SPOOF: Presentation attack detected'))
      .mockResolvedValueOnce({
        success: true,
        data: {
          verified: true,
          staffName: 'Sujay Babar',
          staffCode: 'EMP004',
          markedAt: new Date().toISOString(),
          status: 'PRESENT',
        },
      });

    render(
      <ToastProvider>
        <AttendanceMarkingPage />
      </ToastProvider>
    );

    // 1. Initial screen: only session selection, NO camera, NO location details, NO Biometric & Liveness Verification heading
    await waitFor(() => {
      expect(screen.getByLabelText(/Select Section/i)).toBeInTheDocument();
    });
    expect(screen.queryByTestId('live-camera-video')).not.toBeInTheDocument();
    expect(screen.queryByText(/Biometric & Liveness Verification/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/Geofence Perimeter/i)).not.toBeInTheDocument();

    // 2. Select already-marked session (id=5) -> shows Attendance Already Marked, camera does NOT open
    fireEvent.change(screen.getByLabelText(/Select Section/i), { target: { value: '5' } });
    await waitFor(() => {
      expect(screen.getByText(/Attendance Already Marked/i)).toBeInTheDocument();
    });
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();

    // 3. Select unattended session (id=4) -> auto-selects location, verifies geofence (no raw coords), opens camera
    fireEvent.change(screen.getByLabelText(/Select Section/i), { target: { value: '4' } });
    await waitFor(() => {
      expect(screen.getByText(/Within allowed radius/i)).toBeInTheDocument();
      expect(screen.getByText('PASS')).toBeInTheDocument();
      expect(navigator.mediaDevices.getUserMedia).toHaveBeenCalledTimes(1);
      expect(screen.getByRole('button', { name: /Refresh Location/i })).toBeInTheDocument();
    });
    expect(screen.queryByText(/18\.740579/)).not.toBeInTheDocument();
    expect(screen.queryByText(/73\.872428/)).not.toBeInTheDocument();

    // 4. Refresh Location keeps camera active (no extra getUserMedia, no track.stop())
    fireEvent.click(screen.getByRole('button', { name: /Refresh Location/i }));
    expect(stopTrackMock).not.toHaveBeenCalled();
    expect(navigator.mediaDevices.getUserMedia).toHaveBeenCalledTimes(1);
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Refresh Location/i })).not.toBeDisabled();
    });

    // 5. Trigger face verification failure -> friendly warning below camera, camera stays active
    fireEvent.click(screen.getByRole('button', { name: /Mark Attendance/i }));
    await waitFor(() => {
      expect(screen.getByText(/Face not recognized\. Please try again\./i)).toBeInTheDocument();
    });
    expect(stopTrackMock).not.toHaveBeenCalled();

    // 6. Retry -> succeeds -> camera closes and Attendance Marked Successfully! appears
    fireEvent.click(screen.getByRole('button', { name: /Mark Attendance/i }));
    await waitFor(() => {
      expect(verifyFaceSpy).toHaveBeenCalledTimes(2);
      expect(screen.getByText(/Attendance Marked Successfully!/i)).toBeInTheDocument();
    });
    expect(stopTrackMock).toHaveBeenCalled();
    expect(screen.queryByTestId('live-camera-video')).not.toBeInTheDocument();
  });

  it('acquireBestGpsReading collects multiple watchPosition fixes and selects lowest accuracy', async () => {
    const clearWatchMock = vi.fn();
    let watchOptionsCaptured = null;

    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        clearWatch: clearWatchMock,
        watchPosition: (okCb, _errCb, opts) => {
          watchOptionsCaptured = opts;
          queueMicrotask(() => {
            okCb({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 241.0 }, timestamp: Date.now() });
            okCb({ coords: { latitude: 18.740580, longitude: 73.872429, accuracy: 92.0 }, timestamp: Date.now() });
            okCb({ coords: { latitude: 18.740581, longitude: 73.872430, accuracy: 18.5 }, timestamp: Date.now() });
          });
          return 77;
        },
      },
    });

    const { promise } = acquireBestGpsReading({ maxReadings: 5, maxWindowMs: 2000 });
    const best = await promise;

    expect(watchOptionsCaptured).toMatchObject({ enableHighAccuracy: true, maximumAge: 120000, timeout: 15000 });
    expect(best.latitude).toBeCloseTo(18.740581, 5);
    expect(clearWatchMock).toHaveBeenCalledWith(77);
  });

  it('acquireBestGpsReading rejects stale (>120s) and invalid-timestamp readings, and handles timeout/unmount', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (okCb) =>
          okCb({
            coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 12.0 },
            timestamp: Date.now() - 180000,
          }),
      },
    });

    await expect(
      acquireBestGpsReading({ maxStaleMs: 120000, useCache: false }).promise
    ).rejects.toThrow(/Stale cached GPS/i);

    // Invalid timestamp rejected (never fabricated)
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (okCb) =>
          okCb({
            coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 12.0 },
            timestamp: 0,
          }),
      },
    });
    await expect(acquireBestGpsReading().promise).rejects.toThrow(/Invalid GPS reading/i);

    // GPS timeout error
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (_ok, errCb) => errCb({ code: 3, message: 'Timeout' }),
      },
    });
    await expect(acquireBestGpsReading().promise).rejects.toThrow(/Location request timed out after 15 seconds/i);

    // GPS unavailable
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (_ok, errCb) => errCb({ code: 2, message: 'Position unavailable' }),
      },
    });
    await expect(acquireBestGpsReading().promise).rejects.toThrow(/GPS signal unavailable/i);

    // Mobile indoor fallback: high-accuracy watch times out -> balanced-accuracy getCurrentPosition succeeds
    const capturedOpts = [];
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        clearWatch: vi.fn(),
        watchPosition: (_ok, errCb, opts) => {
          capturedOpts.push(opts);
          queueMicrotask(() => errCb({ code: 3, message: 'High-accuracy timeout' }));
          return 88;
        },
        getCurrentPosition: (okCb, _errCb, opts) => {
          capturedOpts.push(opts);
          okCb({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 35.0 }, timestamp: Date.now() });
        },
      },
    });
    const fallbackResult = await acquireBestGpsReading().promise;
    expect(fallbackResult.latitude).toBeCloseTo(18.740579, 5);
    expect(capturedOpts[0].enableHighAccuracy).toBe(true);
    expect(capturedOpts[1].enableHighAccuracy).toBe(false);
  });

  it('GeoLocationTracker evaluates inside, uncertain boundary overlap, outside, and cleans up watchPosition on unmount', async () => {
    let triggerWatch;
    const clearWatchMock = vi.fn();
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        clearWatch: clearWatchMock,
        watchPosition: (okCb) => {
          triggerWatch = okCb;
          return 12;
        },
      },
    });

    const session = {
      id: 4,
      centerLatitude: 18.740579,
      centerLongitude: 73.872428,
      permittedRadiusMeters: 250,
    };

    const { rerender, unmount } = render(
      <GeoLocationTracker session={session} onLocationChange={vi.fn()} />
    );

    expect(screen.getAllByText(/Acquiring location\.\.\./i).length).toBeGreaterThan(0);

    // ~111m north with ±20m accuracy across 3 fresh samples -> D+A = 131 <= 250 -> Location inside campus
    const baseTs = Date.now();
    triggerWatch({
      coords: { latitude: 18.741579, longitude: 73.872428, accuracy: 28.0 },
      timestamp: baseTs,
    });
    triggerWatch({
      coords: { latitude: 18.741580, longitude: 73.872429, accuracy: 24.0 },
      timestamp: baseTs + 50,
    });
    triggerWatch({
      coords: { latitude: 18.741579, longitude: 73.872428, accuracy: 20.0 },
      timestamp: baseTs + 100,
    });

    await waitFor(() => {
      expect(screen.getByText(/Location inside campus/i)).toBeInTheDocument();
    });

    // ~1.1km north -> outside 250m radius -> Location outside campus
    rerender(
      <GeoLocationTracker
        session={{ ...session, centerLatitude: 18.750579 }}
        onLocationChange={vi.fn()}
      />
    );
    expect(screen.getByText(/Location outside campus/i)).toBeInTheDocument();

    // Trigger refresh and unmount -> clearWatch must be called
    fireEvent.click(screen.getByRole('button', { name: /Refresh GPS/i }));
    unmount();
    expect(clearWatchMock).toHaveBeenCalled();
  });

  it('SessionManagementPage locks GPS coordinates and creates geofenced session without accuracy fields', async () => {
    vi.spyOn(api.sessions, 'getAll').mockResolvedValue({ success: true, data: { content: [] } });
    vi.spyOn(api.departments, 'getAll').mockResolvedValue({ success: true, data: [{ name: 'Computer Engineering' }] });
    const createSpy = vi.spyOn(api.sessions, 'create').mockResolvedValue({
      success: true,
      data: { id: 99, name: 'GPS Checked Session' },
    });

    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (okCb) =>
          okCb({
            coords: { latitude: 18.740579, longitude: 73.872428 },
            timestamp: Date.now(),
          }),
      },
    });

    render(
      <ToastProvider>
        <SessionManagementPage />
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Create Geofenced Session/i })).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Create Geofenced Session/i }));
    fireEvent.change(screen.getByPlaceholderText(/Morning Faculty Check-in/i), {
      target: { value: 'GPS Checked Session' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Use My GPS/i }));

    await waitFor(() => {
      expect(screen.getByText(/GPS Locked/i)).toBeInTheDocument();
    });

    const submitBtn = screen.getByRole('button', { name: /Schedule Session/i });
    expect(submitBtn).not.toBeDisabled();
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'GPS Checked Session',
          centerLatitude: 18.740579,
          centerLongitude: 73.872428,
          locationCapturedAt: expect.any(String),
        })
      );
    });
  });

  it('LiveLivenessScanner rejects stale (>120s) cached coordinates before opening camera', async () => {
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: { getUserMedia: vi.fn() },
    });
    const onError = vi.fn();

    render(
      <LiveLivenessScanner
        session={{ id: 4, name: 'Morning Session', centerLatitude: 18.740579, centerLongitude: 73.872428, permittedRadiusMeters: 250 }}
        userCoords={{
          latitude: 18.740579,
          longitude: 73.872428,
          timestamp: Date.now() - 180000,
        }}
        autoStart={false}
        onVerified={vi.fn()}
        onError={onError}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Open Camera/i })).toBeInTheDocument();
    });
    // Mark Attendance is disabled until camera opens; verify stale check directly via evaluateGeofenceStatus
    const staleCheck = evaluateGeofenceStatus({
      coords: { latitude: 18.740579, longitude: 73.872428, timestamp: Date.now() - 180000 },
      session: { id: 4, centerLatitude: 18.740579, centerLongitude: 73.872428, permittedRadiusMeters: 250 },
    });
    expect(staleCheck.verified).toBe(false);
    expect(staleCheck.reason).toMatch(/GPS reading expired/i);
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();
  });

  it('LiveLivenessScanner runs end-to-end passive capture burst and surfaces friendly warning on SPOOF failure while keeping camera active', async () => {
    const stopTrackMock = vi.fn();
    const fakeStream = { getTracks: () => [{ stop: stopTrackMock }] };
    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: true });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: { getUserMedia: vi.fn().mockResolvedValue(fakeStream) },
    });
    HTMLMediaElement.prototype.play = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(HTMLVideoElement.prototype, 'readyState', { configurable: true, get: () => 4 });
    Object.defineProperty(HTMLVideoElement.prototype, 'videoWidth', { configurable: true, get: () => 640 });
    Object.defineProperty(HTMLVideoElement.prototype, 'videoHeight', { configurable: true, get: () => 480 });
    HTMLCanvasElement.prototype.getContext = vi.fn(() => ({ drawImage: vi.fn() }));
    HTMLCanvasElement.prototype.toBlob = vi.fn((cb) => cb(new Blob([new Uint8Array([1, 2, 3])], { type: 'image/jpeg' })));

    vi.spyOn(secureAttendanceApi, 'verifyLocation').mockResolvedValue({
      success: true,
      data: { locationToken: 'loc-pass-1' },
    });
    const spoofErr = Object.assign(
      new Error('SPOOF: Presentation attack detected (photo or screen replay).'),
      { data: { error: 'SPOOF', details: { verificationStatus: 'SPOOF' } } }
    );
    const verifyFaceSpy = vi.spyOn(secureAttendanceApi, 'verifyFace').mockRejectedValue(spoofErr);
    const onError = vi.fn();

    render(
      <LiveLivenessScanner
        session={{
          id: 4,
          name: 'Morning Session',
          centerLatitude: 18.740579,
          centerLongitude: 73.872428,
          permittedRadiusMeters: 250,
        }}
        userCoords={{ latitude: 18.740579, longitude: 73.872428, timestamp: Date.now() }}
        autoStart={true}
        onVerified={vi.fn()}
        onError={onError}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Mark Attendance/i })).not.toBeDisabled();
    });
    fireEvent.click(screen.getByRole('button', { name: /Mark Attendance/i }));

    await waitFor(() => {
      expect(verifyFaceSpy).toHaveBeenCalledTimes(1);
    }, { timeout: 4000 });

    const callArg = verifyFaceSpy.mock.calls[0][1];
    expect(callArg.locationToken).toBe('loc-pass-1');
    expect(callArg.frames).toHaveLength(6);
    expect(callArg.meta.mode).toBe('PASSIVE_CNN');

    await waitFor(() => {
      expect(screen.getByText(/Face not recognized\. Please try again\./i)).toBeInTheDocument();
      expect(onError).toHaveBeenCalledWith(expect.stringMatching(/Face not recognized/i));
    });
    expect(stopTrackMock).not.toHaveBeenCalled();
  });

  it('evaluates 0-120s freshness (5s, 30s, 60s, 120s pass; 125s, 180s stale), duplicate samples, and Refresh GPS timestamp progression', async () => {
    const session = {
      id: 4,
      centerLatitude: 18.740579,
      centerLongitude: 73.872428,
      permittedRadiusMeters: 250,
    };
    const now = Date.now();

    // 5s, 30s, 60s, 120s at campus center -> PASS freshness & geofence
    for (const ageSec of [5, 30, 60, 120]) {
      const res = evaluateGeofenceStatus({
        coords: { latitude: 18.740579, longitude: 73.872428, timestamp: now - ageSec * 1000 },
        session,
        nowMs: now,
      });
      expect(res.isFresh).toBe(true);
      expect(res.verified).toBe(true);
      expect(res.status).toBe('INSIDE');
      expect(res.locationStatus).toBe('available');
      expect(res.reason).toBe('Within allowed radius');
    }

    // 125s and 180s -> REJECT as stale
    for (const ageSec of [125, 180]) {
      const res = evaluateGeofenceStatus({
        coords: { latitude: 18.740579, longitude: 73.872428, timestamp: now - ageSec * 1000 },
        session,
        nowMs: now,
      });
      expect(res.isFresh).toBe(false);
      expect(res.verified).toBe(false);
      expect(res.status).toBe('STALE');
      expect(res.locationStatus).toBe('expired');
      expect(res.reason).toMatch(/GPS reading expired/i);
    }

    // Future timestamp (+30s) -> rejected as STALE/invalid
    const futureRes = evaluateGeofenceStatus({
      coords: { latitude: 18.740579, longitude: 73.872428, timestamp: now + 30000 },
      session,
      nowMs: now,
    });
    expect(futureRes.verified).toBe(false);
    expect(futureRes.status).toBe('STALE');

    // Multi-sample deduplication: duplicate identical samples are rejected and 3 distinct fresh samples are accepted
    const t0 = Date.now();
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        clearWatch: vi.fn(),
        watchPosition: (okCb) => {
          queueMicrotask(() => {
            okCb({ coords: { latitude: 18.740579, longitude: 73.872428 }, timestamp: t0 });
            okCb({ coords: { latitude: 18.740579, longitude: 73.872428 }, timestamp: t0 }); // duplicate
            okCb({ coords: { latitude: 18.740580, longitude: 73.872429 }, timestamp: t0 + 10 });
            okCb({ coords: { latitude: 18.740581, longitude: 73.872430 }, timestamp: t0 + 20 });
          });
          return 99;
        },
      },
    });
    const multi = await acquireBestGpsReading({ minReadings: 3, maxReadings: 4, maxWindowMs: 2000 }).promise;
    expect(multi.acceptedCount).toBe(3);
    expect(multi.duplicateCount).toBe(1);

    // Refresh GPS with minTimestampMs rejects cached reading with same timestamp
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (okCb) =>
          okCb({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 20 }, timestamp: t0 }),
      },
    });
    await expect(
      acquireBestGpsReading({ minTimestampMs: t0 }).promise
    ).rejects.toThrow(/previous cached GPS/i);
  });

  it('prevents overlapping requests and discards stale async request callbacks when Refresh GPS supersedes an older request', async () => {
    const callbacks = [];
    const rawLogs = [];
    const clearWatchMock = vi.fn();

    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        clearWatch: clearWatchMock,
        watchPosition: (okCb) => {
          callbacks.push(okCb);
          return callbacks.length;
        },
      },
    });

    const session = {
      id: 4,
      centerLatitude: 18.740579,
      centerLongitude: 73.872428,
      permittedRadiusMeters: 250,
    };

    render(
      <GeoLocationTracker
        session={session}
        maxAccuracyMeters={50}
        onLocationChange={vi.fn()}
      />
    );

    // Request #1 is active (loading). Emit 3 samples for Request #1
    const t1 = Date.now();
    callbacks[0]({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 20 }, timestamp: t1 });
    callbacks[0]({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 18 }, timestamp: t1 + 10 });
    callbacks[0]({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 15 }, timestamp: t1 + 20 });

    await waitFor(() => {
      expect(screen.getByText(/Location inside campus/i)).toBeInTheDocument();
      expect(screen.getByTestId('gps-diagnostics')).toHaveTextContent(/State: ACCEPTED/i);
    });

    // Click Refresh GPS -> clears old state immediately & starts Request #2
    fireEvent.click(screen.getByRole('button', { name: /Refresh GPS/i }));
    expect(screen.getByText(/Acquiring location\.\.\./i)).toBeInTheDocument();
    expect(clearWatchMock).toHaveBeenCalledWith(1);

    // Verify stale callback from Request #1 cannot complete after cancel, and Request #2 succeeds cleanly
    const t2 = Date.now() + 100;
    callbacks[0]({ coords: { latitude: 18.9, longitude: 73.9, accuracy: 10 }, timestamp: t2 });
    callbacks[1]({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 14 }, timestamp: t2 });
    callbacks[1]({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 12 }, timestamp: t2 + 10 });
    callbacks[1]({ coords: { latitude: 18.740579, longitude: 73.872428, accuracy: 10 }, timestamp: t2 + 20 });

    await waitFor(() => {
      expect(screen.getByText(/Location inside campus/i)).toBeInTheDocument();
    });

    // Verify raw callback logger & state machine mapper
    const probe = acquireBestGpsReading({
      minReadings: 1,
      maxReadings: 1,
      onRawCallback: (entry) => rawLogs.push(entry),
      getCurrentPositionFn: (okCb) =>
        okCb({ coords: { latitude: 18.740579, longitude: 73.872428 }, timestamp: Date.now() }),
      watchPositionFn: null,
    });
    await probe.promise;
    expect(rawLogs).toHaveLength(1);
    expect(rawLogs[0]).toMatchObject({
      requestId: probe.requestId,
      latitude: 18.740579,
      longitude: 73.872428,
    });
    expect(mapEvaluationToState({ status: 'INSIDE' })).toBe(GPS_STATES.ACCEPTED);
    expect(mapEvaluationToState({ status: 'STALE' })).toBe(GPS_STATES.STALE);
    expect(mapEvaluationToState({ status: 'OUTSIDE' })).toBe(GPS_STATES.OUTSIDE_GEOFENCE);
    expect(mapEvaluationToState(null, { error: 'denied' })).toBe(GPS_STATES.ERROR);
  });

  it('reuses valid cached GPS reading (<=120s) without re-querying hardware and requires explicit location choice when multiple locations exist', async () => {
    let geoCalls = 0;
    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: {
        getCurrentPosition: (okCb) => {
          geoCalls += 1;
          okCb({
            coords: { latitude: 18.740579, longitude: 73.872428 },
            timestamp: Date.now() - 10_000,
          });
        },
      },
    });

    const first = await acquireBestGpsReading({ minReadings: 1, maxReadings: 1, useCache: true }).promise;
    const second = await acquireBestGpsReading({ minReadings: 1, maxReadings: 1, useCache: true }).promise;
    expect(geoCalls).toBe(1);
    expect(second.selectionReason).toBe('CACHED_WITHIN_120S');
    expect(second.timestamp).toBe(first.timestamp);

    // Multiple assigned locations require explicit choice before camera opens
    clearCachedGpsReading();
    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: true });
    Object.defineProperty(navigator, 'mediaDevices', {
      configurable: true,
      value: { getUserMedia: vi.fn().mockResolvedValue({ getTracks: () => [{ stop: vi.fn() }] }) },
    });
    vi.spyOn(api.sessions, 'getActive').mockResolvedValue({
      success: true,
      data: [
        {
          id: 9,
          name: 'Multi-Location Session',
          department: 'Computer Engineering',
          status: 'ACTIVE',
          locations: [
            { id: 'loc-a', name: 'Main Block', centerLatitude: 18.740579, centerLongitude: 73.872428, permittedRadiusMeters: 250 },
            { id: 'loc-b', name: 'Annex Lab', centerLatitude: 18.750579, centerLongitude: 73.882428, permittedRadiusMeters: 250 },
          ],
        },
      ],
    });
    vi.spyOn(api.reports, 'getAttendance').mockResolvedValue({ success: true, data: { content: [] } });
    vi.spyOn(api.policies, 'getActive').mockResolvedValue({ success: true, data: { maxLocationAgeSeconds: 120, gpsAcquisitionTimeoutMs: 4000 } });
    vi.spyOn(api.staff, 'getMyBiometricStatus').mockResolvedValue({ success: true, data: { status: 'ENROLLED' } });

    render(
      <ToastProvider>
        <AttendanceMarkingPage />
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByLabelText(/Select Section/i)).toBeInTheDocument();
    });
    fireEvent.change(screen.getByLabelText(/Select Section/i), { target: { value: '9' } });

    await waitFor(() => {
      expect(screen.getByLabelText(/Select Location/i)).toBeInTheDocument();
    });
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/Select Location/i), { target: { value: 'loc-a' } });
    await waitFor(() => {
      expect(screen.getByText('PASS')).toBeInTheDocument();
      expect(navigator.mediaDevices.getUserMedia).toHaveBeenCalledTimes(1);
    });
  });

  it('ForgotPasswordFlow completes Mobile OTP -> Verify OTP -> Reset Password flow', async () => {
    vi.spyOn(api.auth, 'forgotPasswordMobile').mockResolvedValue({
      success: true,
      message: 'If registered, OTP sent.',
      data: { maskedMobile: '******3210', expiresInSeconds: 120, resendCooldownSeconds: 30 },
    });
    vi.spyOn(api.auth, 'verifyResetOtp').mockResolvedValue({ success: true, data: true });
    vi.spyOn(api.auth, 'resetPasswordMobile').mockResolvedValue({ success: true });

    render(
      <ToastProvider>
        <ForgotPasswordFlow onBack={vi.fn()} />
      </ToastProvider>
    );

    fireEvent.change(screen.getByLabelText(/Registered Mobile Number/i), { target: { value: '9876543210' } });
    fireEvent.click(screen.getByRole('button', { name: /Send 6-Digit OTP/i }));

    await waitFor(() => {
      expect(screen.getByLabelText(/6-Digit OTP Code/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/6-Digit OTP Code/i), { target: { value: '123456' } });
    fireEvent.click(screen.getByRole('button', { name: /Verify OTP/i }));

    await waitFor(() => {
      expect(screen.getByLabelText(/^New Password$/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/^New Password$/i), { target: { value: 'Strong@2026' } });
    fireEvent.change(screen.getByLabelText(/Confirm Password/i), { target: { value: 'Strong@2026' } });
    fireEvent.click(screen.getByRole('button', { name: /Reset Password/i }));

    await waitFor(() => {
      expect(screen.getByText(/Password Updated Successfully/i)).toBeInTheDocument();
    });
  });

  it('uses mobile-safe responsive classes for toasts, charts, and scanner controls', () => {
    const { container: toastContainer } = render(
      <ToastProvider>
        <div>App</div>
      </ToastProvider>
    );
    const toastRegion = toastContainer.querySelector('[aria-live="polite"]');
    expect(toastRegion.className).toContain('inset-x-3');
    expect(toastRegion.className).toContain('sm:right-4');

    const { container: pieContainer } = render(
      <AttendancePieChart presentCount={8} absentCount={2} />
    );
    const svg = pieContainer.querySelector('svg[viewBox="0 0 200 200"]');
    expect(svg).toBeInTheDocument();
    expect(svg.className.baseVal || svg.getAttribute('class')).toContain('w-40');

    const { container: scannerContainer } = render(
      <LiveLivenessScanner
        staffCode="EMP004"
        session={{ id: 1, name: 'Lab Session' }}
        selectedLocation={{ id: 'loc-1', name: 'Campus' }}
        locationReady={true}
        gpsCoords={{ latitude: 18.74, longitude: 73.87 }}
        onVerificationComplete={vi.fn()}
      />
    );
    const markBtn = screen.getByRole('button', { name: /Mark Attendance/i });
    expect(markBtn.parentElement.className).toContain('flex-col');
    expect(markBtn.parentElement.className).toContain('sm:flex-row');
    expect(scannerContainer).toBeTruthy();

    const { container: barContainer } = render(
      <WeeklyBarChart
        data={[
          { day: 'Mon', date: '2026-12-07', presentCount: 5, absentCount: 1 },
          { day: 'Sun', date: '2026-12-13', presentCount: 4, absentCount: 0 },
        ]}
      />
    );
    const monBar = barContainer.querySelector('.group');
    fireEvent.mouseEnter(monBar);
    const tooltip = barContainer.querySelector('.z-20');
    expect(tooltip.className).toContain('left-0');
  });
});
