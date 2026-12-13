import React, { useState, useEffect } from 'react';
import { api } from '../services/api';
import { useAuth } from '../context/AuthContext';
import { CardSkeleton } from '../components/Skeleton';
import { useToast } from '../context/ToastContext';
import { AttendancePieChart } from '../components/AttendancePieChart';
import { WeeklyBarChart } from '../components/WeeklyBarChart';
import { 
  Users, 
  Fingerprint, 
  CheckCircle2, 
  Percent, 
  ShieldCheck, 
  AlertTriangle, 
  RotateCw,
  Building,
  UserCheck,
  Calendar,
  XCircle,
  MapPin,
  ArrowRight,
  Sparkles
} from 'lucide-react';

export const DashboardPage = () => {
  const toast = useToast();
  const { user, canManageSessions, isStaff } = useAuth();
  const [summary, setSummary] = useState(null);
  const [staffSummary, setStaffSummary] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    fetchData();
  }, [canManageSessions]);

  const fetchData = async () => {
    setLoading(true);
    try {
      if (canManageSessions) {
        // Admin / Teacher view
        const res = await api.dashboard.getSummary();
        if (res.success && res.data) {
          setSummary(res.data);
        }
      } else {
        // Staff view
        const res = await api.dashboard.getStaffSummary();
        if (res.success && res.data) {
          setStaffSummary(res.data);
        }
      }
    } catch (err) {
      toast.error('Metrics Error', err.message || 'Failed to load dashboard metrics');
    } finally {
      setLoading(false);
    }
  };

  /* =========================================================================
     STAFF / PERSONAL DASHBOARD VIEW
     ========================================================================= */
  if (!canManageSessions) {
    const presentCount = staffSummary?.presentCount || 0;
    const absentCount = staffSummary?.absentCount || 0;
    const totalSessions = staffSummary?.totalSessions || (presentCount + absentCount);
    const turnoutRate = staffSummary?.attendancePercentage || 0;

    return (
      <div className="space-y-6">
        {/* Staff Header with Personal Profile Badge */}
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
          <div>
            <div className="flex items-center gap-2">
              <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
                Staff Dashboard
              </h1>
              <span className="px-2 py-0.5 text-xs font-semibold rounded-sm bg-blue-500/10 text-blue-400 border border-blue-500/20">
                Personal
              </span>
            </div>
            <p className="text-sm text-slate-400 mt-1">
              Welcome back, <strong className="text-slate-200">{user?.fullName || user?.username}</strong>. Here is your biometric attendance analytics and weekly activity.
            </p>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={fetchData}
              disabled={loading}
              className="inline-flex items-center justify-center gap-2 px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-slate-100 bg-slate-800 hover:bg-slate-700 border border-slate-700 rounded-md transition-colors"
            >
              <RotateCw size={13} className={loading ? 'animate-spin' : ''} />
              <span>Refresh</span>
            </button>
          </div>
        </div>

        {loading ? (
          <CardSkeleton count={4} />
        ) : (
          <>
            {/* Staff Profile Overview Ribbon */}
            <div className="bg-gradient-to-r from-blue-50 via-white to-slate-50 dark:from-blue-950/40 dark:via-slate-900 dark:to-slate-900 border border-blue-200 dark:border-blue-500/20 rounded-lg p-4 sm:p-5 flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div className="flex items-center gap-3.5 min-w-0">
                <div className="w-12 h-12 shrink-0 rounded-full bg-blue-600/20 border border-blue-500/30 flex items-center justify-center text-blue-600 dark:text-blue-400 text-lg font-bold">
                  {(user?.fullName || user?.username || 'S').charAt(0).toUpperCase()}
                </div>
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="text-base font-semibold text-slate-900 dark:text-slate-100 break-words">
                      {staffSummary?.fullName || user?.fullName || user?.username}
                    </span>
                    <span className="font-mono text-xs text-blue-600 dark:text-blue-400 bg-blue-50 dark:bg-blue-950 px-2 py-0.5 rounded border border-blue-200 dark:border-blue-800/60 shrink-0">
                      {staffSummary?.staffCode || user?.staffCode || 'STAFF-USER'}
                    </span>
                  </div>
                  <div className="flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-slate-400 mt-1">
                    <span>{staffSummary?.department || 'Department'}</span>
                    <span>•</span>
                    <span>{staffSummary?.designation || 'Faculty Member'}</span>
                  </div>
                </div>
              </div>

              {/* Biometric Status Flag */}
              <div className="flex items-center gap-3 bg-slate-950/60 border border-slate-800 px-4 py-2 rounded-md">
                <Fingerprint size={20} className={staffSummary?.biometricEnrolled ? 'text-emerald-400' : 'text-amber-400'} />
                <div>
                  <div className="text-[11px] text-slate-400 font-medium">Biometric FaceNet Model</div>
                  <div className={`text-xs font-semibold ${staffSummary?.biometricEnrolled ? 'text-emerald-400' : 'text-amber-400'}`}>
                    {staffSummary?.biometricEnrolled ? 'Active & Trained' : 'Enrollment Required'}
                  </div>
                </div>
              </div>
            </div>

            {/* KPI Cards Grid */}
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
              {/* Attendance Rate */}
              <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
                <div className="flex items-center justify-between text-slate-400">
                  <span className="text-xs font-medium uppercase tracking-wider">Attendance Rate</span>
                  <Percent size={16} className="text-amber-500" />
                </div>
                <div className="mt-2 text-2xl font-bold font-mono text-amber-400">
                  {turnoutRate}%
                </div>
                <p className="text-xs text-slate-500 mt-1">Verified check-in turnout</p>
              </div>

              {/* Present Count */}
              <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
                <div className="flex items-center justify-between text-slate-400">
                  <span className="text-xs font-medium uppercase tracking-wider">Present Sessions</span>
                  <CheckCircle2 size={16} className="text-emerald-500" />
                </div>
                <div className="mt-2 text-2xl font-bold font-mono text-emerald-400">
                  {presentCount}
                </div>
                <p className="text-xs text-slate-500 mt-1">Marked attendance</p>
              </div>

              {/* Absent Count */}
              <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
                <div className="flex items-center justify-between text-slate-400">
                  <span className="text-xs font-medium uppercase tracking-wider">Absent Sessions</span>
                  <XCircle size={16} className="text-rose-500" />
                </div>
                <div className="mt-2 text-2xl font-bold font-mono text-rose-400">
                  {absentCount}
                </div>
                <p className="text-xs text-slate-500 mt-1">Unverified / default absent</p>
              </div>

              {/* Total Assigned Sessions */}
              <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
                <div className="flex items-center justify-between text-slate-400">
                  <span className="text-xs font-medium uppercase tracking-wider">Total Sessions</span>
                  <Calendar size={16} className="text-blue-500" />
                </div>
                <div className="mt-2 text-2xl font-bold font-mono text-blue-400">
                  {totalSessions}
                </div>
                <p className="text-xs text-slate-500 mt-1">Cumulative registered sessions</p>
              </div>
            </div>

            {/* Charts Grid: Pie Chart (Present vs Absent) & Weekly Bar Chart */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {/* Pie Chart */}
              <AttendancePieChart
                presentCount={presentCount}
                absentCount={absentCount}
                title="My Attendance Distribution"
                subtitle="Present vs Absent session history"
                entityName="Sessions"
              />

              {/* Weekly Bar Chart */}
              <WeeklyBarChart
                weeklyData={staffSummary?.weeklyHistory || []}
                title="My Weekly Attendance"
                subtitle="Your daily check-in verification records (Last 7 Days)"
              />
            </div>
          </>
        )}
      </div>
    );
  }

  /* =========================================================================
     ADMIN & TEACHER ENTERPRISE DASHBOARD VIEW
     ========================================================================= */
  const presentToday = summary?.presentTodayCount !== undefined 
    ? summary.presentTodayCount 
    : (summary?.attendanceTodayCount || 0);

  const absentToday = summary?.absentTodayCount !== undefined 
    ? summary.absentTodayCount 
    : Math.max(0, (summary?.totalStaff || 0) - presentToday);

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
            Attendance Dashboard
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Real-time biometric enrollment velocity, geofence compliance, and student/staff attendance analytics.
          </p>
        </div>

        <button
          type="button"
          onClick={fetchData}
          disabled={loading}
          className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-slate-100 bg-slate-800 hover:bg-slate-700 border border-slate-700 rounded-md transition-colors"
        >
          <RotateCw size={13} className={loading ? 'animate-spin' : ''} />
          <span>Refresh Analytics</span>
        </button>
      </div>

      {loading ? (
        <CardSkeleton count={4} />
      ) : (
        <>
          {/* KPI Cards Grid */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {/* Total Staff */}
            <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
              <div className="flex items-center justify-between text-slate-400">
                <span className="text-xs font-medium uppercase tracking-wider">Total Members</span>
                <Users size={16} className="text-blue-500" />
              </div>
              <div className="mt-2 text-2xl font-bold font-mono text-slate-100">
                {summary?.totalStaff || 0}
              </div>
              <p className="text-xs text-slate-500 mt-1">Active staff & student profiles</p>
            </div>

            {/* Enrolled Biometrics */}
            <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
              <div className="flex items-center justify-between text-slate-400">
                <span className="text-xs font-medium uppercase tracking-wider">Biometric Models</span>
                <Fingerprint size={16} className="text-blue-500" />
              </div>
              <div className="mt-2 text-2xl font-bold font-mono text-blue-400">
                {summary?.enrolledStaff || 0}
              </div>
              <p className="text-xs text-slate-500 mt-1">FaceNet embeddings trained</p>
            </div>

            {/* Attendance Today */}
            <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
              <div className="flex items-center justify-between text-slate-400">
                <span className="text-xs font-medium uppercase tracking-wider">Present Today</span>
                <CheckCircle2 size={16} className="text-emerald-500" />
              </div>
              <div className="mt-2 text-2xl font-bold font-mono text-emerald-400">
                {presentToday}
              </div>
              <p className="text-xs text-slate-500 mt-1">Verified check-ins today</p>
            </div>

            {/* Attendance Rate */}
            <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
              <div className="flex items-center justify-between text-slate-400">
                <span className="text-xs font-medium uppercase tracking-wider">Turnout Rate</span>
                <Percent size={16} className="text-amber-500" />
              </div>
              <div className="mt-2 text-2xl font-bold font-mono text-amber-400">
                {summary?.attendanceRatePercent || 0}%
              </div>
              <p className="text-xs text-slate-500 mt-1">Active participation today</p>
            </div>
          </div>

          {/* Core Analytics Grid: Pie Chart & Weekly Bar Chart */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Pie Chart: Present vs Absent Students/Staff */}
            <AttendancePieChart
              presentCount={presentToday}
              absentCount={absentToday}
              title="Attendance Turnout Breakdown"
              subtitle="Present vs Absent Students & Staff (Today)"
              entityName="Active Roster"
            />

            {/* Bar Chart: Weekly Report Analysis */}
            <WeeklyBarChart
              weeklyData={summary?.weeklyStats || []}
              title="Weekly Report Analysis"
              subtitle="Daily Present vs Absent trends (Last 7 Days)"
            />
          </div>

          {/* Department Breakdown & Security Audit */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Department Attendance */}
            <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
              <div className="flex items-center gap-2 mb-4 pb-3 border-b border-slate-800">
                <Building size={16} className="text-blue-500" />
                <h3 className="text-sm font-semibold text-slate-100">Department Attendance (Today)</h3>
              </div>

              {summary?.departmentStats && summary.departmentStats.length > 0 ? (
                <div className="space-y-4">
                  {summary.departmentStats.map((d) => {
                    const pct =
                      d.percentage != null
                        ? Math.min(100, Math.max(0, d.percentage))
                        : d.totalStaff > 0
                        ? Math.round((d.presentToday / d.totalStaff) * 100)
                        : d.presentToday > 0
                        ? 100
                        : 0;
                    return (
                      <div key={d.department} className="space-y-1.5">
                        <div className="flex items-center justify-between text-xs">
                          <span className="text-slate-200 font-medium">{d.department}</span>
                          <span className="font-mono text-slate-400 font-medium">
                            {d.presentToday}{d.totalStaff ? ` / ${d.totalStaff}` : ''} present ({pct}%)
                          </span>
                        </div>
                        <div className="h-1.5 w-full bg-slate-950 rounded-full overflow-hidden border border-slate-800">
                          <div
                            className="h-full bg-blue-600 rounded-full transition-all duration-300"
                            style={{ width: `${pct}%` }}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              ) : (
                <p className="text-xs text-slate-500 italic py-4">No department logs recorded yet today.</p>
              )}
            </div>

            {/* Perimeter & Liveness Security Metrics */}
            <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs">
              <div className="flex items-center gap-2 mb-4 pb-3 border-b border-slate-800">
                <ShieldCheck size={16} className="text-blue-500" />
                <h3 className="text-sm font-semibold text-slate-100">Verification Gate Security</h3>
              </div>

              <div className="space-y-3">
                <div className="bg-slate-950 border border-slate-800 rounded-lg p-4 flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div className="w-8 h-8 rounded-full bg-emerald-500/10 border border-emerald-500/20 flex items-center justify-center text-emerald-400">
                      <ShieldCheck size={18} />
                    </div>
                    <div>
                      <p className="text-xs font-semibold text-slate-200">Authorized In-Perimeter Verifications</p>
                      <p className="text-[11px] text-slate-500 mt-0.5">Biometric match within geofence radius</p>
                    </div>
                  </div>
                  <span className="font-mono text-lg font-bold text-emerald-400">
                    {summary?.successfulVerifications || 0}
                  </span>
                </div>

                <div className="bg-slate-950 border border-slate-800 rounded-lg p-4 flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div className="w-8 h-8 rounded-full bg-red-500/10 border border-red-500/20 flex items-center justify-center text-red-400">
                      <AlertTriangle size={18} />
                    </div>
                    <div>
                      <p className="text-xs font-semibold text-slate-200">Blocked Security Exceptions</p>
                      <p className="text-[11px] text-slate-500 mt-0.5">Out of bounds perimeter or liveness rejections</p>
                    </div>
                  </div>
                  <span className="font-mono text-lg font-bold text-red-400">
                    {summary?.failedVerifications || 0}
                  </span>
                </div>
              </div>
            </div>
          </div>
        </>
      )}
    </div>
  );
};
