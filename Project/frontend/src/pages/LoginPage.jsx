import React, { useState, useEffect } from 'react';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { useToast } from '../context/ToastContext';
import { api } from '../services/api';
import { ForgotPasswordFlow } from '../components/ForgotPasswordFlow';
import { 
  ShieldCheck, 
  Lock, 
  User, 
  LogIn, 
  AlertCircle, 
  CheckCircle2, 
  Loader2, 
  Sun, 
  Moon, 
  KeyRound, 
  Mail, 
  ArrowLeft, 
  Eye, 
  EyeOff, 
  RefreshCw
} from 'lucide-react';

export const LoginPage = () => {
  const { login } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const toast = useToast();

  // Mode: 'login' | 'forgot_request' | 'forgot_verify'
  const [mode, setMode] = useState('login');

  // Login form state
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [successMsg, setSuccessMsg] = useState(null);

  // Forgot password OTP state
  const [identifier, setIdentifier] = useState('');
  const [targetEmail, setTargetEmail] = useState('');
  const [maskedEmail, setMaskedEmail] = useState('');
  const [otpCode, setOtpCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showNewPassword, setShowNewPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [resendTimer, setResendTimer] = useState(0);

  // Countdown timer effect for OTP resend
  useEffect(() => {
    let interval = null;
    if (resendTimer > 0) {
      interval = setInterval(() => {
        setResendTimer((prev) => prev - 1);
      }, 1000);
    }
    return () => {
      if (interval) clearInterval(interval);
    };
  }, [resendTimer]);

  const handleLoginSubmit = async (e) => {
    e.preventDefault();
    setError(null);
    setSuccessMsg(null);
    setLoading(true);
    try {
      await login(username, password);
    } catch (err) {
      setError(err.message || 'Authentication failed. Please verify your username and password.');
    } finally {
      setLoading(false);
    }
  };

  const handleSendOtp = async (e) => {
    if (e) e.preventDefault();
    setError(null);
    setSuccessMsg(null);

    const trimmedId = identifier.trim();
    if (!trimmedId) {
      setError('Please enter your email or username.');
      return;
    }

    setLoading(true);
    try {
      const res = await api.auth.sendPasswordResetOtp(trimmedId);
      const data = res.data || {};
      setTargetEmail(trimmedId);
      setMaskedEmail(data.maskedEmail || trimmedId);
      setOtpCode(''); // Must be entered from actual email inbox
      setResendTimer(60);
      setMode('forgot_verify');
      const msg = res.message || 'Verification OTP code dispatched to your mailbox.';
      setSuccessMsg(msg);
      toast.success('OTP Dispatched', msg);
    } catch (err) {
      setError(err.message || 'Failed to send OTP. Please check SMTP settings in .env.');
    } finally {
      setLoading(false);
    }
  };

  const handleResetPassword = async (e) => {
    e.preventDefault();
    setError(null);
    setSuccessMsg(null);

    if (!otpCode || otpCode.trim().length !== 6) {
      setError('Please enter the valid 6-digit OTP code.');
      return;
    }

    if (!newPassword || newPassword.length < 6) {
      setError('New password must be at least 6 characters long.');
      return;
    }

    if (newPassword !== confirmPassword) {
      setError('Passwords do not match. Please verify your new password.');
      return;
    }

    setLoading(true);
    try {
      const res = await api.auth.resetPassword(targetEmail, otpCode.trim(), newPassword);
      const successText = res.message || 'Password has been successfully changed!';
      
      // Auto pre-fill the login form with new credentials
      setUsername(targetEmail);
      setPassword(newPassword);
      setSuccessMsg(successText);
      toast.success('Password Changed', successText);
      
      // Switch back to login view
      setMode('login');
      setOtpCode('');
      setNewPassword('');
      setConfirmPassword('');
    } catch (err) {
      setError(err.message || 'Failed to reset password. Please check your OTP and try again.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="relative min-h-screen flex flex-col justify-center py-12 px-4 sm:px-6 lg:px-8 bg-slate-950">
      {/* Top right theme toggle */}
      <div className="absolute top-4 right-4 sm:top-6 sm:right-6">
        <button
          type="button"
          onClick={toggleTheme}
          className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-slate-100 bg-slate-900 border border-slate-800 rounded-md shadow-xs transition-colors cursor-pointer"
          title={theme === 'dark' ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
          aria-label="Toggle theme mode"
        >
          {theme === 'dark' ? (
            <>
              <Sun size={14} className="text-amber-400" />
              <span className="hidden sm:inline">Light</span>
            </>
          ) : (
            <>
              <Moon size={14} className="text-blue-500" />
              <span className="hidden sm:inline">Dark</span>
            </>
          )}
        </button>
      </div>

      <div className="sm:mx-auto sm:w-full sm:max-w-md">
        {/* Brand Header */}
        <div className="flex flex-col items-center justify-center">
          <div className="w-16 h-16 rounded-2xl bg-white dark:bg-slate-900/90 border border-slate-200 dark:border-slate-800 p-2 flex items-center justify-center shadow-sm mb-2">
            <img src="/logo-icon.png" alt="BioFence Logo" className="w-full h-full object-contain" />
          </div>
          <img src="/biofence-wordmark.png" alt="BioFence" className="h-9 w-auto object-contain mb-1" />
        </div>
        <h2 className="mt-2 text-center text-xl font-bold tracking-tight text-slate-100">
          {mode === 'login' ? 'Sign in to BioFence Portal' : 'Reset Account Password'}
        </h2>
        <p className="mt-1 text-center text-xs text-slate-400">
          {mode === 'login' 
            ? 'Biometric Facial Recognition & Geofenced Attendance System'
            : mode === 'forgot_mobile'
              ? 'Secure password recovery via Mobile OTP verification'
              : 'Secure password recovery via Email OTP verification'}
        </p>
      </div>

      <div className="mt-8 sm:mx-auto sm:w-full sm:max-w-md">
        <div className="bg-slate-900 py-8 px-6 sm:px-8 border border-slate-800 rounded-xl shadow-xs transition-all">
          {/* Notification Banners */}
          {error && (
            <div 
              role="alert" 
              className="mb-5 flex items-start gap-2.5 p-3 rounded-md bg-red-500/10 border border-red-500/20 text-red-400 text-xs animate-in fade-in"
            >
              <AlertCircle size={16} className="shrink-0 mt-0.5" />
              <div className="leading-relaxed">{error}</div>
            </div>
          )}

          {successMsg && (
            <div 
              role="alert" 
              className="mb-5 flex items-start gap-2.5 p-3 rounded-md bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs animate-in fade-in"
            >
              <CheckCircle2 size={16} className="shrink-0 mt-0.5" />
              <div className="leading-relaxed">{successMsg}</div>
            </div>
          )}

          {/* VIEW 1: REGULAR LOGIN */}
          {mode === 'login' && (
            <>
              <form onSubmit={handleLoginSubmit} className="space-y-4">
                <div>
                  <label 
                    htmlFor="username" 
                    className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5"
                  >
                    Username or Email
                  </label>
                  <div className="relative rounded-md shadow-xs">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
                      <User size={16} />
                    </div>
                    <input
                      id="username"
                      name="username"
                      type="text"
                      autoComplete="username"
                      required
                      value={username}
                      onChange={(e) => setUsername(e.target.value)}
                      className="block w-full rounded-md border border-slate-700 bg-slate-950 pl-9 pr-3 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
                      placeholder="e.g. admin or EMP001"
                    />
                  </div>
                </div>

                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <label 
                      htmlFor="password" 
                      className="block text-xs font-medium text-slate-300 uppercase tracking-wider"
                    >
                      Password
                    </label>
                    <button
                      type="button"
                      onClick={() => {
                        setError(null);
                        setSuccessMsg(null);
                        setMode('forgot_mobile');
                      }}
                      className="text-xs font-medium text-blue-400 hover:text-blue-300 transition-colors flex items-center gap-1 cursor-pointer"
                    >
                      <KeyRound size={12} />
                      Forgot password?
                    </button>
                  </div>
                  <div className="relative rounded-md shadow-xs">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
                      <Lock size={16} />
                    </div>
                    <input
                      id="password"
                      name="password"
                      type="password"
                      autoComplete="current-password"
                      required
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      className="block w-full rounded-md border border-slate-700 bg-slate-950 pl-9 pr-3 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
                      placeholder="••••••••"
                    />
                  </div>
                </div>

                <div className="pt-2">
                  <button
                    type="submit"
                    disabled={loading}
                    className="w-full flex justify-center items-center gap-2 py-2.5 px-4 rounded-md text-sm font-medium text-white bg-blue-600 hover:bg-blue-500 focus:outline-hidden focus:ring-2 focus:ring-offset-2 focus:ring-offset-slate-900 focus:ring-blue-500 disabled:opacity-50 disabled:cursor-not-allowed transition-colors shadow-xs cursor-pointer"
                  >
                    {loading ? (
                      <>
                        <Loader2 size={16} className="animate-spin" />
                        <span>Signing in...</span>
                      </>
                    ) : (
                      <>
                        <LogIn size={16} />
                        <span>Sign In</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            </>
          )}

          {/* VIEW 2B: FORGOT PASSWORD VIA MOBILE OTP */}
          {mode === 'forgot_mobile' && (
            <ForgotPasswordFlow
              onBack={() => {
                setError(null);
                setSuccessMsg(null);
                setMode('login');
              }}
            />
          )}

          {/* VIEW 2: FORGOT PASSWORD - STEP 1 (REQUEST OTP) */}
          {mode === 'forgot_request' && (
            <div className="space-y-4">
              <div className="flex items-center justify-between pb-3 border-b border-slate-800">
                <div className="flex items-center gap-2">
                  <div className="p-1.5 rounded-md bg-blue-500/10 border border-blue-500/20 text-blue-400">
                    <KeyRound size={16} />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold text-slate-100">Password Recovery</h3>
                    <p className="text-[11px] text-slate-400">Step 1 of 2: Request email OTP</p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    setError(null);
                    setSuccessMsg(null);
                    setMode('login');
                  }}
                  className="flex items-center gap-1 text-xs text-slate-400 hover:text-slate-200 transition-colors cursor-pointer"
                >
                  <ArrowLeft size={14} />
                  <span>Back</span>
                </button>
              </div>

              <p className="text-xs text-slate-300 leading-relaxed">
                Enter your institutional email address or login username. A secure 6-digit One-Time Password (OTP) will be sent to verify your identity.
              </p>

              <form onSubmit={handleSendOtp} className="space-y-4">
                <div>
                  <label 
                    htmlFor="identifier" 
                    className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5"
                  >
                    Registered Email or Username
                  </label>
                  <div className="relative rounded-md shadow-xs">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
                      <Mail size={16} />
                    </div>
                    <input
                      id="identifier"
                      name="identifier"
                      type="text"
                      required
                      value={identifier}
                      onChange={(e) => setIdentifier(e.target.value)}
                      className="block w-full rounded-md border border-slate-700 bg-slate-950 pl-9 pr-3 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
                      placeholder="e.g. admin@attendance.edu or admin"
                    />
                  </div>
                </div>

                <div className="pt-2">
                  <button
                    type="submit"
                    disabled={loading || !identifier.trim()}
                    className="w-full flex justify-center items-center gap-2 py-2.5 px-4 rounded-md text-sm font-medium text-white bg-blue-600 hover:bg-blue-500 focus:outline-hidden focus:ring-2 focus:ring-offset-2 focus:ring-offset-slate-900 focus:ring-blue-500 disabled:opacity-50 disabled:cursor-not-allowed transition-colors shadow-xs cursor-pointer"
                  >
                    {loading ? (
                      <>
                        <Loader2 size={16} className="animate-spin" />
                        <span>Sending OTP Code...</span>
                      </>
                    ) : (
                      <>
                        <Mail size={16} />
                        <span>Send Email OTP</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            </div>
          )}

          {/* VIEW 3: FORGOT PASSWORD - STEP 2 (VERIFY OTP & SET NEW PASSWORD) */}
          {mode === 'forgot_verify' && (
            <div className="space-y-4">
              <div className="flex items-center justify-between pb-3 border-b border-slate-800">
                <div className="flex items-center gap-2">
                  <div className="p-1.5 rounded-md bg-emerald-500/10 border border-emerald-500/20 text-emerald-400">
                    <ShieldCheck size={16} />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold text-slate-100">Set New Password</h3>
                    <p className="text-[11px] text-slate-400">Step 2 of 2: Verify OTP & Reset</p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    setError(null);
                    setSuccessMsg(null);
                    setMode('forgot_request');
                  }}
                  className="flex items-center gap-1 text-xs text-slate-400 hover:text-slate-200 transition-colors cursor-pointer"
                >
                  <ArrowLeft size={14} />
                  <span>Change Email</span>
                </button>
              </div>

              {/* Recipient summary banner */}
              <div className="p-2.5 rounded-md bg-slate-950 border border-slate-800 flex items-center justify-between text-xs">
                <span className="text-slate-400">Recipient:</span>
                <span className="font-mono text-blue-400 font-medium">{maskedEmail || targetEmail}</span>
              </div>

              {/* Mailbox instruction banner */}
              <div className="p-2.5 rounded-md bg-blue-500/10 border border-blue-500/20 flex items-center gap-2 text-xs text-blue-300">
                <Mail size={15} className="shrink-0 text-blue-400" />
                <span>We sent a 6-digit OTP code to your mailbox. Please check your inbox and spam folder.</span>
              </div>

              <form onSubmit={handleResetPassword} className="space-y-3.5">
                {/* 6-digit OTP Input */}
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <label 
                      htmlFor="otpCode" 
                      className="block text-xs font-medium text-slate-300 uppercase tracking-wider"
                    >
                      6-Digit OTP Code
                    </label>
                    <button
                      type="button"
                      disabled={resendTimer > 0 || loading}
                      onClick={() => handleSendOtp()}
                      className="text-xs text-blue-400 hover:text-blue-300 disabled:text-slate-500 disabled:cursor-not-allowed transition-colors flex items-center gap-1 cursor-pointer"
                    >
                      <RefreshCw size={11} className={loading ? 'animate-spin' : ''} />
                      {resendTimer > 0 ? `Resend code in ${resendTimer}s` : 'Resend OTP'}
                    </button>
                  </div>
                  <div className="relative rounded-md shadow-xs">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
                      <ShieldCheck size={16} />
                    </div>
                    <input
                      id="otpCode"
                      name="otpCode"
                      type="text"
                      maxLength={6}
                      required
                      value={otpCode}
                      onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                      className="block w-full rounded-md border border-slate-700 bg-slate-950 pl-9 pr-3 py-2 text-base font-mono tracking-widest text-slate-100 placeholder-slate-600 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
                      placeholder="••••••"
                    />
                  </div>
                </div>

                {/* New Password */}
                <div>
                  <label 
                    htmlFor="newPassword" 
                    className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5"
                  >
                    New Password
                  </label>
                  <div className="relative rounded-md shadow-xs">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
                      <Lock size={16} />
                    </div>
                    <input
                      id="newPassword"
                      name="newPassword"
                      type={showNewPassword ? 'text' : 'password'}
                      required
                      minLength={6}
                      value={newPassword}
                      onChange={(e) => setNewPassword(e.target.value)}
                      className="block w-full rounded-md border border-slate-700 bg-slate-950 pl-9 pr-9 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
                      placeholder="Minimum 6 characters"
                    />
                    <button
                      type="button"
                      onClick={() => setShowNewPassword(!showNewPassword)}
                      className="absolute inset-y-0 right-0 flex items-center pr-3 text-slate-400 hover:text-slate-200 transition-colors cursor-pointer"
                      aria-label="Toggle password visibility"
                    >
                      {showNewPassword ? <EyeOff size={15} /> : <Eye size={15} />}
                    </button>
                  </div>
                </div>

                {/* Confirm Password */}
                <div>
                  <label 
                    htmlFor="confirmPassword" 
                    className="block text-xs font-medium text-slate-300 uppercase tracking-wider mb-1.5"
                  >
                    Confirm New Password
                  </label>
                  <div className="relative rounded-md shadow-xs">
                    <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
                      <Lock size={16} />
                    </div>
                    <input
                      id="confirmPassword"
                      name="confirmPassword"
                      type={showConfirmPassword ? 'text' : 'password'}
                      required
                      minLength={6}
                      value={confirmPassword}
                      onChange={(e) => setConfirmPassword(e.target.value)}
                      className="block w-full rounded-md border border-slate-700 bg-slate-950 pl-9 pr-9 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
                      placeholder="Re-enter new password"
                    />
                    <button
                      type="button"
                      onClick={() => setShowConfirmPassword(!showConfirmPassword)}
                      className="absolute inset-y-0 right-0 flex items-center pr-3 text-slate-400 hover:text-slate-200 transition-colors cursor-pointer"
                      aria-label="Toggle confirm password visibility"
                    >
                      {showConfirmPassword ? <EyeOff size={15} /> : <Eye size={15} />}
                    </button>
                  </div>
                  {confirmPassword && newPassword !== confirmPassword && (
                    <p className="mt-1 text-[11px] text-red-400">Passwords do not match.</p>
                  )}
                </div>

                <div className="pt-2">
                  <button
                    type="submit"
                    disabled={loading || otpCode.length !== 6 || !newPassword || newPassword !== confirmPassword}
                    className="w-full flex justify-center items-center gap-2 py-2.5 px-4 rounded-md text-sm font-medium text-white bg-emerald-600 hover:bg-emerald-500 focus:outline-hidden focus:ring-2 focus:ring-offset-2 focus:ring-offset-slate-900 focus:ring-emerald-500 disabled:opacity-50 disabled:cursor-not-allowed transition-colors shadow-xs cursor-pointer"
                  >
                    {loading ? (
                      <>
                        <Loader2 size={16} className="animate-spin" />
                        <span>Updating Password...</span>
                      </>
                    ) : (
                      <>
                        <CheckCircle2 size={16} />
                        <span>Save Password & Return to Login</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
