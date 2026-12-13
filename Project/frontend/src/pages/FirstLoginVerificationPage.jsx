import React, { useState, useEffect } from 'react';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { api } from '../services/api';
import {
  ShieldCheck,
  Smartphone,
  KeyRound,
  Lock,
  Eye,
  EyeOff,
  Loader2,
  AlertCircle,
  CheckCircle2,
  RefreshCw,
  LogOut,
} from 'lucide-react';

const STRONG_PWD_REGEX = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9]).{8,100}$/;

export const FirstLoginVerificationPage = () => {
  const { user, logout, updateSession } = useAuth();
  const toast = useToast();

  const [step, setStep] = useState(user?.mobileVerified ? 'password' : 'otp');
  const [otpSent, setOtpSent] = useState(false);
  const [maskedMobile, setMaskedMobile] = useState('');
  const [otp, setOtp] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showNew, setShowNew] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [resendTimer, setResendTimer] = useState(0);
  const [expiryTimer, setExpiryTimer] = useState(0);

  useEffect(() => {
    if (user?.mobileVerified) {
      setStep('password');
    }
  }, [user?.mobileVerified]);

  useEffect(() => {
    if (resendTimer <= 0 && expiryTimer <= 0) return undefined;
    const id = setInterval(() => {
      setResendTimer((t) => (t > 0 ? t - 1 : 0));
      setExpiryTimer((t) => (t > 0 ? t - 1 : 0));
    }, 1000);
    return () => clearInterval(id);
  }, [resendTimer, expiryTimer]);

  const handleSendOtp = async () => {
    setError(null);
    setLoading(true);
    try {
      const res = await api.auth.firstLoginSendOtp();
      const data = res.data || {};
      setOtpSent(true);
      setMaskedMobile(data.maskedMobile || 'registered mobile');
      setResendTimer(data.resendCooldownSeconds || 30);
      setExpiryTimer(data.expiresInSeconds || 120);
      toast.success('OTP Sent', res.message || 'Verification OTP sent to your registered mobile.');
    } catch (err) {
      setError(err.message || 'Could not send verification OTP.');
    } finally {
      setLoading(false);
    }
  };

  const handleVerifyOtp = async (e) => {
    e.preventDefault();
    setError(null);
    if (!/^\d{6}$/.test(otp.trim())) {
      setError('Enter the 6-digit numeric OTP.');
      return;
    }
    setLoading(true);
    try {
      const res = await api.auth.firstLoginVerifyOtp(otp.trim());
      if (res.success && res.data) {
        updateSession(null, res.data);
        setStep('password');
        toast.success('Mobile Verified', 'Please set a new permanent password.');
      }
    } catch (err) {
      setError(err.message || 'Invalid or expired OTP.');
    } finally {
      setLoading(false);
    }
  };

  const handleChangeTempPassword = async (e) => {
    e.preventDefault();
    setError(null);
    if (!STRONG_PWD_REGEX.test(newPassword)) {
      setError('Password must be 8+ characters with uppercase, lowercase, number, and special character.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setError('New password and confirm password do not match.');
      return;
    }

    setLoading(true);
    try {
      const res = await api.auth.firstLoginChangePassword(newPassword, confirmPassword);
      if (res.success && res.data) {
        updateSession(res.data.token, res.data.user);
        toast.success('Account Verified', 'Welcome to BioFence! Your account is now active.');
      }
    } catch (err) {
      setError(err.message || 'Failed to update temporary password.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-4">
      <div className="w-full max-w-md bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-xl space-y-5">
        <div className="flex items-center justify-between border-b border-slate-800 pb-4">
          <div className="flex items-center gap-2.5">
            <div className="w-10 h-10 rounded-xl bg-blue-600/20 border border-blue-500/30 flex items-center justify-center text-blue-400">
              <ShieldCheck size={22} />
            </div>
            <div>
              <h1 className="text-base font-bold text-slate-100">First-Time Account Verification</h1>
              <p className="text-xs text-slate-400">@{user?.username} • {user?.staffCode || 'Staff'}</p>
            </div>
          </div>
          <button
            type="button"
            onClick={logout}
            className="text-xs text-slate-400 hover:text-red-400 inline-flex items-center gap-1 cursor-pointer"
          >
            <LogOut size={13} /> Sign Out
          </button>
        </div>

        {/* Step Indicator */}
        <div className="grid grid-cols-2 gap-2 text-xs">
          <div className={`p-2 rounded-lg border text-center font-medium ${step === 'otp' ? 'bg-blue-600/15 border-blue-500/40 text-blue-300' : 'bg-emerald-500/10 border-emerald-500/30 text-emerald-400'}`}>
            1. Mobile OTP
          </div>
          <div className={`p-2 rounded-lg border text-center font-medium ${step === 'password' ? 'bg-blue-600/15 border-blue-500/40 text-blue-300' : 'bg-slate-950 border-slate-800 text-slate-500'}`}>
            2. New Password
          </div>
        </div>

        {error && (
          <div role="alert" className="p-3 rounded-lg bg-red-500/10 border border-red-500/20 text-red-400 text-xs flex items-start gap-2">
            <AlertCircle size={15} className="shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        {step === 'otp' && (
          <div className="space-y-4">
            <div className="p-3.5 rounded-xl bg-slate-950 border border-slate-800 text-xs text-slate-300 flex items-start gap-2.5">
              <Smartphone size={16} className="text-blue-400 shrink-0 mt-0.5" />
              <div>
                Verify your registered mobile number{maskedMobile ? ` (${maskedMobile})` : ''} with a 6-digit OTP before accessing BioFence.
              </div>
            </div>

            {!otpSent ? (
              <button
                type="button"
                disabled={loading}
                onClick={handleSendOtp}
                className="w-full py-2.5 px-4 bg-blue-600 hover:bg-blue-500 text-white rounded-lg text-sm font-semibold inline-flex items-center justify-center gap-2 disabled:opacity-50 cursor-pointer"
              >
                {loading && <Loader2 size={16} className="animate-spin" />}
                <span>Send Verification OTP</span>
              </button>
            ) : (
              <form onSubmit={handleVerifyOtp} className="space-y-3">
                <div className="flex items-center justify-between text-xs text-slate-400">
                  <span>Enter 6-digit OTP</span>
                  <span className={expiryTimer > 0 ? 'text-amber-400 font-mono' : 'text-red-400 font-mono'}>
                    {expiryTimer > 0
                      ? `Expires in ${Math.floor(expiryTimer / 60)}:${String(expiryTimer % 60).padStart(2, '0')}`
                      : 'OTP Expired'}
                  </span>
                </div>
                <div className="relative">
                  <KeyRound size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
                  <input
                    type="text"
                    inputMode="numeric"
                    maxLength={6}
                    value={otp}
                    onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                    placeholder="6-digit OTP"
                    className="w-full pl-9 pr-3 py-2.5 text-sm tracking-[0.35em] font-mono bg-slate-950 border border-slate-800 rounded-lg text-slate-100 focus:outline-hidden focus:ring-2 focus:ring-blue-500"
                    required
                  />
                </div>
                <button
                  type="submit"
                  disabled={loading || otp.length !== 6}
                  className="w-full py-2.5 px-4 bg-blue-600 hover:bg-blue-500 text-white rounded-lg text-sm font-semibold inline-flex items-center justify-center gap-2 disabled:opacity-50 cursor-pointer"
                >
                  {loading && <Loader2 size={16} className="animate-spin" />}
                  <span>Verify Mobile OTP</span>
                </button>
                <button
                  type="button"
                  disabled={loading || resendTimer > 0}
                  onClick={handleSendOtp}
                  className="w-full py-2 px-3 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-medium inline-flex items-center justify-center gap-1.5 disabled:opacity-50 cursor-pointer"
                >
                  <RefreshCw size={13} />
                  <span>{resendTimer > 0 ? `Resend OTP in ${resendTimer}s` : 'Resend OTP'}</span>
                </button>
              </form>
            )}
          </div>
        )}

        {step === 'password' && (
          <form onSubmit={handleChangeTempPassword} className="space-y-4">
            <div className="p-3 rounded-lg bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs flex items-center gap-2">
              <CheckCircle2 size={15} className="shrink-0" />
              <span>Mobile verified. Change your temporary password to continue.</span>
            </div>

            <div>
              <label htmlFor="first-new-pwd" className="block text-xs font-medium text-slate-300 mb-1.5">
                New Password
              </label>
              <div className="relative">
                <Lock size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
                <input
                  id="first-new-pwd"
                  type={showNew ? 'text' : 'password'}
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="Min 8 chars, upper, lower, digit, symbol"
                  className="w-full pl-9 pr-10 py-2.5 text-sm bg-slate-950 border border-slate-800 rounded-lg text-slate-100 focus:outline-hidden focus:ring-2 focus:ring-blue-500"
                  required
                />
                <button
                  type="button"
                  onClick={() => setShowNew((v) => !v)}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-500 hover:text-slate-300 cursor-pointer"
                >
                  {showNew ? <EyeOff size={15} /> : <Eye size={15} />}
                </button>
              </div>
            </div>

            <div>
              <label htmlFor="first-confirm-pwd" className="block text-xs font-medium text-slate-300 mb-1.5">
                Confirm Password
              </label>
              <div className="relative">
                <Lock size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
                <input
                  id="first-confirm-pwd"
                  type={showConfirm ? 'text' : 'password'}
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  placeholder="Confirm new password"
                  className="w-full pl-9 pr-10 py-2.5 text-sm bg-slate-950 border border-slate-800 rounded-lg text-slate-100 focus:outline-hidden focus:ring-2 focus:ring-blue-500"
                  required
                />
                <button
                  type="button"
                  onClick={() => setShowConfirm((v) => !v)}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-500 hover:text-slate-300 cursor-pointer"
                >
                  {showConfirm ? <EyeOff size={15} /> : <Eye size={15} />}
                </button>
              </div>
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full py-2.5 px-4 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-sm font-semibold inline-flex items-center justify-center gap-2 disabled:opacity-50 cursor-pointer"
            >
              {loading && <Loader2 size={16} className="animate-spin" />}
              <span>Save Password & Continue</span>
            </button>
          </form>
        )}
      </div>
    </div>
  );
};
