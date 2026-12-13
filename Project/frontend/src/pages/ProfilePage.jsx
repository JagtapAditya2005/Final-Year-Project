import React, { useState, useEffect, useRef } from 'react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { StatusBadge } from '../components/StatusBadge';
import { api } from '../services/api';
import {
  Mail,
  Phone,
  Building2,
  Fingerprint,
  KeyRound,
  Lock,
  Loader2,
  CheckCircle2,
  AlertCircle,
  Eye,
  EyeOff,
  Camera,
  Sparkles,
  Video,
  Trash2,
  UserCheck,
} from 'lucide-react';

export const ProfilePage = () => {
  const { user, isAdmin, isTeacher, updateSession } = useAuth();
  const toast = useToast();

  const [newUsername, setNewUsername] = useState(user?.username || '');
  const [usernameLoading, setUsernameLoading] = useState(false);
  const [usernameError, setUsernameError] = useState(null);
  const [usernameSuccess, setUsernameSuccess] = useState(null);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showCurrent, setShowCurrent] = useState(false);
  const [showNew, setShowNew] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [success, setSuccess] = useState(null);

  // Real Biometric Enrollment State & Self-Enrollment
  const [bioStatus, setBioStatus] = useState(null);
  const [staffSummary, setStaffSummary] = useState(null);
  const [bioLoading, setBioLoading] = useState(true);
  const [consentChecked, setConsentChecked] = useState(false);
  const [capturedFrames, setCapturedFrames] = useState([]);
  const [cameraActive, setCameraActive] = useState(false);
  const [enrolling, setEnrolling] = useState(false);
  const videoRef = useRef(null);
  const streamRef = useRef(null);

  useEffect(() => {
    let active = true;
    const loadBio = async () => {
      try {
        const [bioRes, summaryRes] = await Promise.all([
          api.staff.getMyBiometricStatus(),
          api.dashboard.getStaffSummary().catch(() => null),
        ]);
        if (active && bioRes?.success && bioRes?.data) {
          setBioStatus(bioRes.data);
          setConsentChecked(Boolean(bioRes.data.consentGiven));
        }
        if (active && summaryRes?.success && summaryRes?.data) {
          setStaffSummary(summaryRes.data);
        }
      } catch {
        // Non-staff admin accounts may not have a staff profile
      } finally {
        if (active) setBioLoading(false);
      }
    };
    loadBio();
    return () => {
      active = false;
      if (streamRef.current) {
        streamRef.current.getTracks().forEach((t) => t.stop());
      }
    };
  }, []);

  const getRole = () => {
    if (isAdmin) return 'ADMIN';
    if (isTeacher) return 'TEACHER';
    return 'STAFF';
  };

  useEffect(() => {
    if (user?.username) {
      setNewUsername(user.username);
    }
  }, [user?.username]);

  const handleChangeUsername = async (e) => {
    e.preventDefault();
    setUsernameError(null);
    setUsernameSuccess(null);

    const trimmed = newUsername.trim();
    if (trimmed.length < 3 || trimmed.length > 50) {
      setUsernameError('Username must be between 3 and 50 characters.');
      return;
    }
    if (!/^[A-Za-z0-9_.-]+$/.test(trimmed)) {
      setUsernameError('Username may only contain letters, numbers, underscores, dots, or hyphens.');
      return;
    }
    if (trimmed === user?.username) {
      setUsernameError('New username must be different from your current username.');
      return;
    }

    setUsernameLoading(true);
    try {
      const res = await api.auth.changeUsername(trimmed);
      if (res.success && res.data) {
        if (typeof updateSession === 'function') {
          updateSession(res.data.token, res.data.user);
        }
        setUsernameSuccess(`Username updated to "${res.data.user?.username || trimmed}".`);
        toast.success('Username Updated', `Your login username is now ${res.data.user?.username || trimmed}.`);
      }
    } catch (err) {
      setUsernameError(err.message || 'Failed to update username.');
    } finally {
      setUsernameLoading(false);
    }
  };

  const handleChangePassword = async (e) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    if (!currentPassword) {
      setError('Please enter your current password.');
      return;
    }
    if (!newPassword || newPassword.length < 6) {
      setError('New password must be at least 6 characters long.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setError('New passwords do not match.');
      return;
    }

    setLoading(true);
    try {
      const res = await api.auth.changePassword(currentPassword, newPassword);
      const msg = res.message || 'Password changed successfully.';
      setSuccess(msg);
      toast.success('Password Updated', msg);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
    } catch (err) {
      setError(err.message || 'Failed to update password.');
      toast.error('Update Failed', err.message);
    } finally {
      setLoading(false);
    }
  };

  const startSelfCamera = async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 640 }, height: { ideal: 480 }, facingMode: 'user' },
        audio: false,
      });
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play().catch(() => {});
      }
      setCameraActive(true);
    } catch (err) {
      toast.error('Camera Error', err.message || 'Could not access webcam.');
    }
  };

  const stopSelfCamera = () => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    setCameraActive(false);
  };

  const captureBurstSamples = async () => {
    if (!videoRef.current) return;
    const batch = [];
    for (let i = 0; i < 6; i++) {
      const video = videoRef.current;
      const canvas = document.createElement('canvas');
      canvas.width = video.videoWidth || 640;
      canvas.height = video.videoHeight || 480;
      canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height);
      batch.push(canvas.toDataURL('image/jpeg', 0.88));
      await new Promise((r) => setTimeout(r, 250));
    }
    setCapturedFrames((prev) => [...prev, ...batch]);
    toast.success('Samples Captured', 'Added 6 face frames for enrollment.');
  };

  const handleSelfEnroll = async () => {
    if (!consentChecked) {
      toast.warning('Consent Required', 'Please check the biometric consent checkbox first.');
      return;
    }
    if (capturedFrames.length < 3) {
      toast.warning('More Samples Needed', 'Please capture at least 3 clear face photos.');
      return;
    }
    setEnrolling(true);
    try {
      const res = await api.staff.enrollMyBiometric({
        faceImages: capturedFrames,
        consentGiven: true,
        consentVersion: 'v1.0',
      });
      if (res.success && res.data) {
        setBioStatus(res.data);
        setCapturedFrames([]);
        stopSelfCamera();
        toast.success('Biometrics Enrolled', 'Your FaceNet templates were updated cleanly.');
      }
    } catch (err) {
      toast.error('Enrollment Failed', err.message || 'Could not enroll biometrics');
    } finally {
      setEnrolling(false);
    }
  };

  return (
    <div className="max-w-4xl mx-auto space-y-6">
      {/* Page Header */}
      <div className="pb-4 border-b border-slate-800">
        <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
          User Account & Biometrics
        </h1>
        <p className="text-sm text-slate-400 mt-1">
          Identity credentials, assigned department details, and biometric consent status.
        </p>
      </div>

      {/* Main Profile Card */}
      <div className="bg-slate-900 border border-slate-800 rounded-lg p-6 shadow-xs space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-6 border-b border-slate-800">
          <div className="flex items-center gap-4">
            <div className="w-14 h-14 rounded-full bg-slate-800 border border-slate-700 flex items-center justify-center text-slate-200 text-lg font-bold">
              {(user?.fullName || user?.username || 'U').charAt(0).toUpperCase()}
            </div>
            <div>
              <h2 className="text-lg font-semibold text-slate-100">
                {user?.fullName || user?.username}
              </h2>
              <div className="flex items-center gap-2 mt-1 flex-wrap">
                <span className="font-mono text-xs text-blue-500 font-medium">
                  {user?.staffCode || 'N/A'}
                </span>
                <span className="text-slate-500">•</span>
                <span className="font-mono text-xs text-slate-400">
                  @{user?.username}
                </span>
                <span className="text-slate-500">•</span>
                <StatusBadge status={getRole()} size="sm" />
              </div>
            </div>
          </div>

          <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-medium bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
            Active Session
          </span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div className="bg-slate-950 p-4 rounded-md border border-slate-800">
            <div className="flex items-center gap-2 text-xs font-medium text-slate-400 uppercase tracking-wider mb-1">
              <Mail size={14} className="text-blue-500" />
              <span>Email Address</span>
            </div>
            <p className="text-sm font-semibold text-slate-200 truncate">{user?.email || 'N/A'}</p>
          </div>

          <div className="bg-slate-950 p-4 rounded-md border border-slate-800">
            <div className="flex items-center gap-2 text-xs font-medium text-slate-400 uppercase tracking-wider mb-1">
              <Phone size={14} className="text-blue-500" />
              <span>Mobile Number</span>
            </div>
            <p className="text-sm font-semibold text-slate-200 truncate">
              {user?.mobileNumber || user?.phone || 'N/A'}
            </p>
          </div>

          <div className="bg-slate-950 p-4 rounded-md border border-slate-800">
            <div className="flex items-center gap-2 text-xs font-medium text-slate-400 uppercase tracking-wider mb-1">
              <Building2 size={14} className="text-blue-500" />
              <span>Department & Role</span>
            </div>
            <p className="text-sm font-semibold text-slate-200 truncate">
              {user?.department || staffSummary?.department || 'Not Assigned'}
            </p>
            {(user?.designation || staffSummary?.designation) && (
              <p className="text-xs text-slate-400 mt-0.5 truncate">
                {user?.designation || staffSummary?.designation}
              </p>
            )}
          </div>
        </div>
      </div>

      {/* Username Change Card */}
      <div className="bg-slate-900 border border-slate-800 rounded-lg p-6 shadow-xs">
        <div className="flex items-center gap-2 mb-4 pb-3 border-b border-slate-800">
          <UserCheck size={18} className="text-blue-500" />
          <div>
            <h3 className="text-sm font-semibold text-slate-100">Update Login Username</h3>
            <p className="text-xs text-slate-400">Change the username you use to sign in to BioFence</p>
          </div>
        </div>

        {usernameError && (
          <div role="alert" className="mb-4 flex items-start gap-2.5 p-3 rounded-md bg-red-500/10 border border-red-500/20 text-red-500 text-xs">
            <AlertCircle size={16} className="shrink-0 mt-0.5" />
            <div>{usernameError}</div>
          </div>
        )}

        {usernameSuccess && (
          <div role="status" className="mb-4 flex items-start gap-2.5 p-3 rounded-md bg-emerald-500/10 border border-emerald-500/20 text-emerald-500 text-xs">
            <CheckCircle2 size={16} className="shrink-0 mt-0.5" />
            <div>{usernameSuccess}</div>
          </div>
        )}

        <form onSubmit={handleChangeUsername} className="flex flex-col sm:flex-row items-stretch sm:items-end gap-3 max-w-md">
          <div className="flex-1">
            <label htmlFor="profile-username-input" className="block text-xs font-medium text-slate-300 mb-1.5">
              Username
            </label>
            <input
              id="profile-username-input"
              type="text"
              value={newUsername}
              onChange={(e) => setNewUsername(e.target.value)}
              placeholder="Enter new username"
              className="w-full px-3 py-2 text-sm bg-slate-950 border border-slate-800 rounded-md text-slate-100 focus:outline-hidden focus:ring-2 focus:ring-blue-500 font-mono"
            />
          </div>
          <button
            type="submit"
            disabled={usernameLoading}
            className="inline-flex items-center justify-center gap-2 px-4 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-sm font-semibold transition-colors disabled:opacity-50 cursor-pointer shrink-0"
          >
            {usernameLoading && <Loader2 size={15} className="animate-spin" />}
            <span>Update Username</span>
          </button>
        </form>
      </div>

      {/* Password Change Card */}
      <div className="bg-slate-900 border border-slate-800 rounded-lg p-6 shadow-xs">
        <div className="flex items-center gap-2 mb-4 pb-3 border-b border-slate-800">
          <KeyRound size={18} className="text-blue-500" />
          <div>
            <h3 className="text-sm font-semibold text-slate-100">Security Credentials & Password</h3>
            <p className="text-xs text-slate-400">Update your account authentication password</p>
          </div>
        </div>

        {error && (
          <div role="alert" className="mb-4 flex items-start gap-2.5 p-3 rounded-md bg-red-500/10 border border-red-500/20 text-red-500 text-xs">
            <AlertCircle size={16} className="shrink-0 mt-0.5" />
            <div>{error}</div>
          </div>
        )}

        {success && (
          <div role="alert" className="mb-4 flex items-start gap-2.5 p-3 rounded-md bg-emerald-500/10 border border-emerald-500/20 text-emerald-600 text-xs">
            <CheckCircle2 size={16} className="shrink-0 mt-0.5" />
            <div>{success}</div>
          </div>
        )}

        <form onSubmit={handleChangePassword} className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div>
            <label className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5">
              Current Password
            </label>
            <div className="relative rounded-md shadow-xs">
              <input
                type={showCurrent ? 'text' : 'password'}
                required
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                className="block w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2 pr-9 text-sm text-slate-100"
                placeholder="Current password"
              />
              <button
                type="button"
                onClick={() => setShowCurrent(!showCurrent)}
                className="absolute inset-y-0 right-0 flex items-center pr-2.5 text-slate-400 cursor-pointer"
              >
                {showCurrent ? <EyeOff size={14} /> : <Eye size={14} />}
              </button>
            </div>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5">
              New Password
            </label>
            <div className="relative rounded-md shadow-xs">
              <input
                type={showNew ? 'text' : 'password'}
                required
                minLength={6}
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                className="block w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2 pr-9 text-sm text-slate-100"
                placeholder="Min. 6 chars"
              />
              <button
                type="button"
                onClick={() => setShowNew(!showNew)}
                className="absolute inset-y-0 right-0 flex items-center pr-2.5 text-slate-400 cursor-pointer"
              >
                {showNew ? <EyeOff size={14} /> : <Eye size={14} />}
              </button>
            </div>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5">
              Confirm Password
            </label>
            <input
              type="password"
              required
              minLength={6}
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              className="block w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100"
              placeholder="Confirm new password"
            />
          </div>

          <div className="sm:col-span-3 flex justify-end pt-2">
            <button
              type="submit"
              disabled={loading || !currentPassword || !newPassword || newPassword !== confirmPassword}
              className="flex items-center gap-2 px-4 py-2 rounded-md text-sm font-medium text-white bg-blue-600 hover:bg-blue-500 disabled:opacity-50 cursor-pointer"
            >
              {loading ? <Loader2 size={16} className="animate-spin" /> : <Lock size={15} />}
              <span>{loading ? 'Updating...' : 'Update Password'}</span>
            </button>
          </div>
        </form>
      </div>

      {/* Real Biometric Status & Self-Enrollment Card */}
      <div className="bg-slate-900 border border-slate-800 rounded-lg p-6 shadow-xs space-y-4">
        <div className="flex items-center gap-2 pb-3 border-b border-slate-800">
          <Fingerprint size={18} className="text-blue-500" />
          <h3 className="text-sm font-semibold text-slate-100">FaceNet Biometric Enrollment & Consent</h3>
        </div>

        {bioLoading ? (
          <p className="text-xs text-slate-400">Checking biometric enrollment status...</p>
        ) : !bioStatus ? (
          <p className="text-xs text-slate-400">
            No staff profile linked to this account. Biometric verification applies to staff profiles.
          </p>
        ) : (
          <>
            <div className="bg-slate-950 border border-slate-800 rounded-lg p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="space-y-1">
                <div className="flex items-center gap-2">
                  <StatusBadge status={bioStatus.status} size="sm" />
                  <span className="font-mono text-xs text-slate-400">
                    {bioStatus.modelVersion || 'facenet-vggface2-v2'}
                  </span>
                </div>
                <p className="text-xs text-slate-400">
                  Only 512-dimensional face embeddings are stored; raw photos are discarded after enrollment.
                </p>
              </div>
              <div className="text-left sm:text-right">
                <span className="text-[10px] font-semibold text-slate-500 uppercase tracking-wider block">
                  Enrolled Samples
                </span>
                <span className="font-mono text-xl font-bold text-blue-500 block mt-0.5">
                  {bioStatus.totalSamples || 0} samples
                </span>
              </div>
            </div>

            <div className="space-y-3 pt-2">
              <label className="flex items-start gap-2 text-xs text-slate-300 cursor-pointer">
                <input
                  type="checkbox"
                  checked={consentChecked}
                  onChange={(e) => setConsentChecked(e.target.checked)}
                  className="mt-0.5 accent-blue-600"
                />
                <span>
                  I give explicit institutional consent to store and verify my 512-D facial embedding templates solely for attendance verification (Policy v1.0).
                </span>
              </label>

              <div className="relative w-full max-w-md h-52 bg-slate-950 rounded-lg overflow-hidden border border-slate-800 flex items-center justify-center">
                <video
                  ref={videoRef}
                  autoPlay
                  playsInline
                  muted
                  className={`w-full h-full object-cover ${cameraActive ? 'block' : 'hidden'}`}
                />
                {!cameraActive && (
                  <div className="text-center p-4 space-y-2">
                    <Video size={28} className="mx-auto text-slate-500" />
                    <button
                      type="button"
                      onClick={startSelfCamera}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-xs font-medium cursor-pointer"
                    >
                      <Camera size={14} />
                      <span>Start Camera for Re-Enrollment</span>
                    </button>
                  </div>
                )}
              </div>

              {cameraActive && (
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={captureBurstSamples}
                    className="inline-flex items-center gap-1.5 px-4 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-xs font-semibold cursor-pointer"
                  >
                    <Sparkles size={14} />
                    <span>Capture 6 Live Samples</span>
                  </button>
                  <button
                    type="button"
                    onClick={stopSelfCamera}
                    className="px-3 py-2 bg-slate-800 text-slate-200 rounded-md text-xs cursor-pointer"
                  >
                    Stop Camera
                  </button>
                </div>
              )}

              {capturedFrames.length > 0 && (
                <div className="space-y-2">
                  <div className="flex items-center justify-between text-xs">
                    <span className="text-slate-300 font-medium">
                      Captured Frames ({capturedFrames.length})
                    </span>
                    <button
                      type="button"
                      onClick={() => setCapturedFrames([])}
                      className="inline-flex items-center gap-1 text-red-500 hover:underline cursor-pointer"
                    >
                      <Trash2 size={12} /> Clear
                    </button>
                  </div>
                  <button
                    type="button"
                    disabled={enrolling}
                    onClick={handleSelfEnroll}
                    className="inline-flex items-center gap-2 px-4 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-md text-xs font-semibold disabled:opacity-50 cursor-pointer"
                  >
                    {enrolling && <Loader2 size={14} className="animate-spin" />}
                    <span>Save & Update My Biometric Templates</span>
                  </button>
                </div>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );
};
