import React, { useState, useEffect } from 'react';
import { useAuth } from '../context/AuthContext';
import { api } from '../services/api';
import { StatusBadge } from '../components/StatusBadge';
import { TableSkeleton } from '../components/Skeleton';
import { EmptyState } from '../components/EmptyState';
import { Pagination } from '../components/Pagination';
import { useToast } from '../context/ToastContext';
import { 
  FileText, 
  Download, 
  Filter, 
  Edit3, 
  X, 
  Loader2, 
  Calendar, 
  Building, 
  RotateCcw,
  Search,
  User,
  Hash,
  ShieldCheck,
  Clock,
  CheckCircle2,
  AlertCircle
} from 'lucide-react';

export const ReportsPage = () => {
  const { user, isStaff, isAdmin, isTeacher, canManageSessions } = useAuth();
  const toast = useToast();
  
  // Tab state: 'attendance' or 'logs' (Admin/Teacher only)
  const [activeTab, setActiveTab] = useState('attendance');

  // Attendance Records State
  const [records, setRecords] = useState([]);
  const [totalItems, setTotalItems] = useState(0);
  const [page, setPage] = useState(1);
  const pageSize = 15;
  const [loading, setLoading] = useState(true);
  
  // Verification Attempts / Security Logs State
  const [verificationLogs, setVerificationLogs] = useState([]);
  const [totalVerificationLogs, setTotalVerificationLogs] = useState(0);
  const [loadingLogs, setLoadingLogs] = useState(false);

  // Filter states
  const [sessionId, setSessionId] = useState('');
  const [sessionList, setSessionList] = useState([]);
  const [department, setDepartment] = useState('');
  const [status, setStatus] = useState('');
  const [staffSearch, setStaffSearch] = useState('');
  const [debouncedStaffSearch, setDebouncedStaffSearch] = useState('');
  const [departmentsList, setDepartmentsList] = useState([]);
  const [selectedStaffId, setSelectedStaffId] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [exporting, setExporting] = useState(false);

  // Staff list for Admin/Teacher dropdown filter
  const [staffList, setStaffList] = useState([]);

  // Correction Modal
  const [showCorrectionModal, setShowCorrectionModal] = useState(false);
  const [selectedRecord, setSelectedRecord] = useState(null);
  const [newStatus, setNewStatus] = useState('MANUALLY_VERIFIED');
  const [correctionReason, setCorrectionReason] = useState('');
  const [submittingCorrection, setSubmittingCorrection] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => {
      setDebouncedStaffSearch(staffSearch);
    }, 300);
    return () => clearTimeout(timer);
  }, [staffSearch]);

  // Load staff list, departments & attendance sessions for filter dropdowns
  useEffect(() => {
    api.departments.getAll(true)
      .then((res) => {
        if (res?.success && Array.isArray(res.data)) {
          setDepartmentsList(res.data.map((d) => d.name));
        }
      })
      .catch(() => {});

    if (canManageSessions) {
      api.staff.getAll({ size: 100 })
        .then((res) => {
          if (res.success && res.data) {
            setStaffList(res.data.content || []);
          }
        })
        .catch((err) => {
          console.warn('Could not load staff list for filter dropdown:', err);
        });

      api.sessions.getAll({ size: 100 })
        .then((res) => {
          if (res.success && res.data) {
            setSessionList(res.data.content || []);
          }
        })
        .catch((err) => {
          console.warn('Could not load sessions list for filter dropdown:', err);
        });
    }
  }, [canManageSessions]);

  useEffect(() => {
    if (activeTab === 'attendance') {
      fetchRecords();
    } else {
      fetchVerificationLogs();
    }
  }, [activeTab, page, sessionId, department, status, debouncedStaffSearch, selectedStaffId, startDate, endDate]);

  const buildQueryParams = () => {
    const params = {
      page: page - 1, // backend is 0-indexed
      size: pageSize,
      ...(sessionId ? { sessionId } : {}),
      ...(department ? { department } : {}),
      ...(status ? { status } : {}),
      ...(debouncedStaffSearch ? { staffSearch: debouncedStaffSearch.trim() } : {}),
      ...(selectedStaffId ? { staffProfileId: selectedStaffId } : {}),
      ...(startDate ? { fromTime: new Date(startDate + 'T00:00:00').toISOString() } : {}),
      ...(endDate ? { toTime: new Date(endDate + 'T23:59:59').toISOString() } : {}),
    };
    return params;
  };

  const fetchRecords = async () => {
    setLoading(true);
    try {
      const params = buildQueryParams();
      const res = await api.reports.getAttendance(params);
      if (res.success && res.data) {
        setRecords(res.data.content || []);
        setTotalItems(res.data.totalElements || 0);
      }
    } catch (err) {
      toast.error('Reports Load Error', err.message || 'Failed to fetch attendance reports');
    } finally {
      setLoading(false);
    }
  };

  const fetchVerificationLogs = async () => {
    setLoadingLogs(true);
    try {
      const params = {
        page: page - 1,
        size: pageSize,
        ...(sessionId ? { sessionId } : {}),
      };
      const res = await api.reports.getVerificationLogs(params);
      if (res.success && res.data) {
        setVerificationLogs(res.data.content || []);
        setTotalVerificationLogs(res.data.totalElements || 0);
      }
    } catch (err) {
      toast.error('Logs Load Error', err.message || 'Failed to fetch verification logs');
    } finally {
      setLoadingLogs(false);
    }
  };

  const handleExportCsv = async () => {
    setExporting(true);
    try {
      const params = {
        ...(sessionId ? { sessionId } : {}),
        ...(department ? { department } : {}),
        ...(status ? { status } : {}),
        ...(staffSearch ? { staffSearch: staffSearch.trim() } : {}),
        ...(selectedStaffId ? { staffProfileId: selectedStaffId } : {}),
        ...(startDate ? { fromTime: new Date(startDate + 'T00:00:00').toISOString() } : {}),
        ...(endDate ? { toTime: new Date(endDate + 'T23:59:59').toISOString() } : {}),
      };
      const blob = await api.reports.exportCsv(params);
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      const targetPrefix = isStaff 
        ? `my_attendance_${user?.staffCode || 'record'}` 
        : (staffSearch || selectedStaffId) ? 'staff_specific_attendance' : 'attendance_report';
      a.download = `${targetPrefix}_${new Date().toISOString().slice(0, 10)}.csv`;
      document.body.appendChild(a);
      a.click();
      window.URL.revokeObjectURL(url);
      document.body.removeChild(a);
      toast.success('Report Exported', 'CSV report downloaded to your device.');
    } catch (err) {
      toast.error('Export Error', err.message || 'Failed to export CSV report');
    } finally {
      setExporting(false);
    }
  };

  const resetFilters = () => {
    setSessionId('');
    setDepartment('');
    setStatus('');
    setStaffSearch('');
    setSelectedStaffId('');
    setStartDate('');
    setEndDate('');
    setPage(1);
  };

  const hasActiveFilters = Boolean(
    sessionId || department || status || staffSearch || selectedStaffId || startDate || endDate
  );

  const openCorrection = (record) => {
    setSelectedRecord(record);
    setNewStatus(record.status);
    setCorrectionReason('');
    setShowCorrectionModal(true);
  };

  const handleSaveCorrection = async (e) => {
    e.preventDefault();
    if (!selectedRecord) return;
    setSubmittingCorrection(true);
    try {
      const res = await api.attendance.correct(selectedRecord.id, {
        status: newStatus,
        reason: correctionReason,
      });
      if (res.success) {
        toast.success(
          'Attendance Corrected',
          `Record #${selectedRecord.id} updated with audit justification.`
        );
        setShowCorrectionModal(false);
        fetchRecords();
      }
    } catch (err) {
      toast.error('Correction Failed', err.message || 'Could not update record');
    } finally {
      setSubmittingCorrection(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
              {isStaff ? 'My Attendance Records' : 'Staff Attendance Reports & Security Logs'}
            </h1>
            {isStaff && (
              <span className="hidden sm:inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-mono font-medium bg-blue-500/10 text-blue-400 border border-blue-500/20">
                <User size={12} />
                {user?.staffCode || 'STAFF'}
              </span>
            )}
          </div>
          <p className="text-sm text-slate-400 mt-1">
            {isStaff
              ? 'Your personal attendance history, check-in timestamps, and biometric verification status.'
              : 'Multi-session attendance tracking, FaceNet verification attempts, geofence compliance, and audit trails.'}
          </p>
        </div>

        {activeTab === 'attendance' && (
          <button
            type="button"
            onClick={handleExportCsv}
            disabled={exporting}
            className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-4 py-2 bg-slate-800 hover:bg-slate-750 text-slate-200 border border-slate-700 rounded-md text-sm font-medium transition-colors shadow-xs disabled:opacity-50"
          >
            {exporting ? (
              <>
                <Loader2 size={16} className="animate-spin text-blue-500" />
                <span>Generating CSV...</span>
              </>
            ) : (
              <>
                <Download size={16} />
                <span>Export CSV</span>
              </>
            )}
          </button>
        )}
      </div>

      {/* Admin / Teacher View Mode Tabs */}
      {canManageSessions && (
        <div className="flex overflow-x-auto border-b border-slate-800 gap-4 text-xs font-medium">
          <button
            type="button"
            onClick={() => { setActiveTab('attendance'); setPage(1); }}
            className={`pb-2.5 flex items-center gap-2 border-b-2 transition-colors shrink-0 whitespace-nowrap ${
              activeTab === 'attendance'
                ? 'border-blue-500 text-blue-400 font-semibold'
                : 'border-transparent text-slate-400 hover:text-slate-200'
            }`}
          >
            <FileText size={15} />
            <span>Attendance Records ({totalItems})</span>
          </button>

          <button
            type="button"
            onClick={() => { setActiveTab('logs'); setPage(1); }}
            className={`pb-2.5 flex items-center gap-2 border-b-2 transition-colors shrink-0 whitespace-nowrap ${
              activeTab === 'logs'
                ? 'border-blue-500 text-blue-400 font-semibold'
                : 'border-transparent text-slate-400 hover:text-slate-200'
            }`}
          >
            <ShieldCheck size={15} />
            <span>Verification Attempts & Security Logs ({totalVerificationLogs})</span>
          </button>
        </div>
      )}

      {/* Filter Toolbar */}
      <div className="bg-slate-900 border border-slate-800 rounded-lg p-3.5 space-y-3">
        <div className="grid grid-cols-1 sm:flex sm:flex-wrap items-center gap-2.5">
          <div className="flex items-center gap-1.5 text-xs text-slate-400 font-semibold px-1">
            <Filter size={14} className="text-blue-400" />
            <span>Filters:</span>
          </div>

          {/* Session-wise Filter (Admin / Teacher & Staff) */}
          <div className="relative w-full sm:w-auto sm:min-w-[200px]">
            <select
              value={sessionId}
              onChange={(e) => {
                setSessionId(e.target.value);
                setPage(1);
              }}
              className="w-full sm:max-w-[260px] bg-slate-950 border border-slate-800 rounded-md px-3 py-1.5 text-xs text-slate-200 focus:outline-hidden focus:ring-1 focus:ring-blue-500 truncate"
              title="Filter by specific attendance session"
            >
              <option value="">All Attendance Sessions</option>
              {sessionList.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} ({s.department ? s.department : 'All Depts'})
                </option>
              ))}
            </select>
          </div>

          {/* Admin / Teacher Specific Staff ID & Staff Search Filters */}
          {canManageSessions && activeTab === 'attendance' && (
            <>
              {/* Filter by Staff ID / Code Text Input */}
              <div className="relative w-full sm:w-auto sm:min-w-[200px]">
                <Hash size={13} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400" />
                <input
                  type="text"
                  value={staffSearch}
                  onChange={(e) => {
                    setStaffSearch(e.target.value);
                    if (e.target.value) setSelectedStaffId('');
                    setPage(1);
                  }}
                  placeholder="Filter by Staff ID (e.g. EMP001 or 1)"
                  className="w-full bg-slate-950 border border-slate-800 rounded-md pl-8 pr-7 py-1.5 text-xs text-slate-200 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  title="Search specific staff using Staff ID or Employee Code"
                />
                {staffSearch && (
                  <button
                    type="button"
                    onClick={() => { setStaffSearch(''); setPage(1); }}
                    className="absolute right-2 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-200 p-0.5"
                    title="Clear ID search"
                  >
                    <X size={12} />
                  </button>
                )}
              </div>

              {/* Quick Select Staff Dropdown */}
              <select
                value={selectedStaffId}
                onChange={(e) => {
                  setSelectedStaffId(e.target.value);
                  if (e.target.value) setStaffSearch('');
                  setPage(1);
                }}
                className="w-full sm:w-auto sm:max-w-[230px] bg-slate-950 border border-slate-800 rounded-md px-3 py-1.5 text-xs text-slate-200 focus:outline-hidden focus:ring-1 focus:ring-blue-500 truncate"
                title="Select specific staff profile"
              >
                <option value="">All Staff Members</option>
                {staffList.map((st) => (
                  <option key={st.id} value={st.id}>
                    {st.staffCode} - {st.fullName}
                  </option>
                ))}
              </select>

              {/* Department Filter (Admin/Teacher) */}
              <select
                value={department}
                onChange={(e) => { setDepartment(e.target.value); setPage(1); }}
                className="w-full sm:w-auto bg-slate-950 border border-slate-800 rounded-md px-3 py-1.5 text-xs text-slate-200 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
              >
                <option value="">All Departments</option>
                {departmentsList.map((dept) => (
                  <option key={dept} value={dept}>{dept}</option>
                ))}
              </select>
            </>
          )}

          {/* Status Filter (Available on attendance tab) */}
          {activeTab === 'attendance' && (
            <select
              value={status}
              onChange={(e) => { setStatus(e.target.value); setPage(1); }}
              className="w-full sm:w-auto bg-slate-950 border border-slate-800 rounded-md px-3 py-1.5 text-xs text-slate-200 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
            >
              <option value="">All Statuses</option>
              <option value="PRESENT">Present</option>
              <option value="MANUALLY_VERIFIED">Manually Verified</option>
              <option value="EXCUSED">Excused</option>
              <option value="ABSENT">Absent</option>
            </select>
          )}

          {/* Date Range Filters */}
          <div className="w-full sm:w-auto flex flex-wrap sm:flex-nowrap items-center gap-1.5 text-xs text-slate-300 bg-slate-950 border border-slate-800 rounded-md px-2.5 py-1.5 sm:py-1">
            <Calendar size={13} className="text-slate-400 shrink-0" />
            <input
              type="date"
              value={startDate}
              onChange={(e) => { setStartDate(e.target.value); setPage(1); }}
              className="flex-1 sm:flex-initial min-w-0 bg-transparent text-xs text-slate-200 focus:outline-hidden"
              title="From Date"
            />
            <span className="text-slate-600">→</span>
            <input
              type="date"
              value={endDate}
              onChange={(e) => { setEndDate(e.target.value); setPage(1); }}
              className="flex-1 sm:flex-initial min-w-0 bg-transparent text-xs text-slate-200 focus:outline-hidden"
              title="To Date"
            />
          </div>

          {/* Reset Filters Button */}
          {hasActiveFilters && (
            <button
              type="button"
              onClick={resetFilters}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:text-white bg-slate-800 hover:bg-slate-700 border border-slate-700 rounded-md transition-colors"
              title="Reset all active filters"
            >
              <RotateCcw size={12} />
              <span>Reset</span>
            </button>
          )}
        </div>

        {/* Status / Active Filter Context Banner */}
        <div className="flex flex-wrap items-center justify-between text-xs text-slate-400 pt-2 border-t border-slate-800/80 gap-2">
          <div className="flex items-center gap-2 flex-wrap">
            <span>
              {activeTab === 'attendance'
                ? `${totalItems} ${totalItems === 1 ? 'record found' : 'records found'}`
                : `${totalVerificationLogs} ${totalVerificationLogs === 1 ? 'log attempt found' : 'log attempts found'}`}
            </span>
            {sessionId && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-xs bg-indigo-500/10 text-indigo-400 border border-indigo-500/20 text-[11px]">
                <Clock size={11} />
                Session: {sessionList.find(s => s.id.toString() === sessionId.toString())?.name || `#${sessionId}`}
              </span>
            )}
            {(staffSearch || selectedStaffId) && activeTab === 'attendance' && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-xs bg-blue-500/10 text-blue-400 border border-blue-500/20 text-[11px] font-mono">
                Staff: {staffSearch || staffList.find(s => s.id.toString() === selectedStaffId.toString())?.staffCode || selectedStaffId}
              </span>
            )}
            {department && activeTab === 'attendance' && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-xs bg-blue-500/10 text-blue-400 border border-blue-500/20 text-[11px]">
                Dept: {department}
              </span>
            )}
            {isStaff && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-xs bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 text-[11px]">
                Showing your personal records
              </span>
            )}
          </div>
          {canManageSessions && !staffSearch && !selectedStaffId && !sessionId && (
            <span className="text-[11px] text-slate-500">
              Admin & Teacher View: Showing records across all sessions & staff members
            </span>
          )}
        </div>
      </div>

      {/* Main Content Area */}
      {/* Main Content Area */}
      {activeTab === 'attendance' ? (
        loading ? (
          <TableSkeleton rows={6} cols={7} />
        ) : records.length === 0 ? (
          <EmptyState
            icon={FileText}
            title={isStaff ? "No personal attendance records found" : "No attendance records found"}
            description={
              hasActiveFilters
                ? 'No attendance records match the selected filter criteria. Try adjusting the session, staff, or date filters.'
                : isStaff
                ? 'You have not marked attendance for any active sessions yet. Check the "Mark Attendance" tab to verify in.'
                : 'Records will appear here once sessions are scheduled or staff members verify attendance.'
            }
            actionLabel={hasActiveFilters ? 'Reset Filters' : undefined}
            onAction={hasActiveFilters ? resetFilters : undefined}
          />
        ) : (
          <div className="space-y-4">
            {/* DESKTOP TABLE VIEW (hidden on mobile, visible on md+) */}
            <div className="hidden md:block bg-slate-900 border border-slate-800 rounded-lg overflow-hidden shadow-xs">
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="bg-white dark:bg-slate-950 text-[11px] font-semibold text-slate-600 dark:text-slate-400 uppercase tracking-wider border-b border-slate-200 dark:border-slate-800">
                    <tr className="bg-white dark:bg-slate-950">
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Check-In / Out</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Staff Member</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Department</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Session</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Status</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Distance / Worked</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Confidence</th>
                      {canManageSessions && <th className="py-3.5 px-4 text-right bg-white dark:bg-slate-950">Override</th>}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800 text-slate-300">
                    {records.map((r) => (
                      <tr key={r.id} className="hover:bg-slate-800/40 transition-colors">
                        <td className="py-3 px-4 text-xs">
                          <div className="text-slate-200">
                            {new Date(r.markedAt).toLocaleDateString([], { month: 'short', day: 'numeric', year: 'numeric' })}
                          </div>
                          <div className="text-slate-500 mt-0.5 font-mono">
                            {new Date(r.markedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                            {r.checkOutAt ? ` → ${new Date(r.checkOutAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}` : ''}
                          </div>
                        </td>
                        <td className="py-3 px-4">
                          <div className="font-medium text-slate-100 flex items-center gap-1.5">
                            {r.staffName}
                            {isStaff && (
                              <span className="text-[10px] font-semibold uppercase px-1 py-0.2 rounded-xs bg-blue-500/10 text-blue-400 border border-blue-500/20">
                                You
                              </span>
                            )}
                          </div>
                          <span className="font-mono text-xs text-blue-400">{r.staffCode}</span>
                        </td>
                        <td className="py-3 px-4 text-xs text-slate-400">
                          {r.department}
                        </td>
                        <td className="py-3 px-4 text-xs text-slate-300">
                          {r.sessionName}
                        </td>
                        <td className="py-3 px-4">
                          <StatusBadge status={r.status} size="sm" />
                          {r.corrected && (
                            <div className="text-[10px] text-amber-400/90 mt-0.5">
                              Override: {r.correctedByName || 'Admin'}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4 font-mono text-xs text-slate-300">
                          <div>{r.distanceMeters != null ? `${r.distanceMeters.toFixed(1)}m` : '—'}</div>
                          {r.workedMinutes != null && (
                            <div className="text-[11px] text-blue-500 mt-0.5">
                              {Math.floor(r.workedMinutes / 60)}h {r.workedMinutes % 60}m
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4 font-mono text-xs text-emerald-400 font-semibold">
                          {r.confidenceScore != null ? `${(r.confidenceScore * 100).toFixed(1)}%` : '—'}
                        </td>
                        {canManageSessions && (
                          <td className="py-3 px-4 text-right">
                            <button
                              type="button"
                              onClick={() => openCorrection(r)}
                              className="inline-flex items-center gap-1 px-2.5 py-1 text-xs font-medium text-slate-300 hover:text-slate-100 bg-slate-800 hover:bg-slate-700 border border-slate-700 rounded-md transition-colors"
                              title="Audit Override"
                            >
                              <Edit3 size={13} />
                              <span>Correct</span>
                            </button>
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {/* MOBILE CARDS VIEW (visible on mobile, hidden on md+) */}
            <div className="md:hidden space-y-3">
              {records.map((r) => (
                <div 
                  key={r.id} 
                  className="bg-slate-900 border border-slate-800 rounded-lg p-4 space-y-3 shadow-xs"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="flex items-center gap-1.5">
                        <span className="font-mono text-xs font-semibold text-blue-400">
                          {r.staffCode}
                        </span>
                        {isStaff && (
                          <span className="text-[10px] font-semibold uppercase px-1 py-0.2 rounded-xs bg-blue-500/10 text-blue-400 border border-blue-500/20">
                            You
                          </span>
                        )}
                      </div>
                      <h3 className="text-sm font-semibold text-slate-100 mt-0.5">{r.staffName}</h3>
                      <p className="text-xs text-slate-500">{r.sessionName} • {r.department}</p>
                    </div>
                    <div className="text-right">
                      <StatusBadge status={r.status} size="sm" />
                      <div className="text-[10px] text-slate-500 mt-1">
                        {new Date(r.markedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                      </div>
                    </div>
                  </div>

                  <div className="pt-2 border-t border-slate-800/80 grid grid-cols-2 gap-2 text-xs">
                    <div>
                      <span className="text-[10px] uppercase text-slate-500 block">Distance</span>
                      <span className="font-mono text-slate-200">
                        {r.distanceMeters != null ? `${r.distanceMeters.toFixed(1)}m` : '—'}
                      </span>
                    </div>
                    <div>
                      <span className="text-[10px] uppercase text-slate-500 block">Confidence</span>
                      <span className="font-mono text-emerald-400 font-medium">
                        {r.confidenceScore != null ? `${(r.confidenceScore * 100).toFixed(1)}%` : '—'}
                      </span>
                    </div>
                  </div>

                  {canManageSessions && (
                    <div className="pt-2 border-t border-slate-800/80 flex justify-end">
                      <button
                        type="button"
                        onClick={() => openCorrection(r)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-300 bg-slate-800 border border-slate-700 rounded-md"
                      >
                        <Edit3 size={13} />
                        <span>Audit Override</span>
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>

            {/* Attendance Pagination */}
            <Pagination
              currentPage={page - 1}
              totalPages={Math.max(1, Math.ceil(totalItems / pageSize))}
              totalElements={totalItems}
              pageSize={pageSize}
              onPageChange={(zeroIdx) => setPage(zeroIdx + 1)}
            />
          </div>
        )
      ) : (
        /* VERIFICATION ATTEMPTS & SECURITY LOGS TAB */
        loadingLogs ? (
          <TableSkeleton rows={6} cols={7} />
        ) : verificationLogs.length === 0 ? (
          <EmptyState
            icon={ShieldCheck}
            title="No verification attempt logs recorded"
            description={
              sessionId
                ? 'No biometric or geofence verification attempts found for the selected session.'
                : 'Verification logs and security audit entries will appear here when staff attempt attendance verification.'
            }
            actionLabel={sessionId ? 'Show All Sessions' : undefined}
            onAction={sessionId ? () => setSessionId('') : undefined}
          />
        ) : (
          <div className="space-y-4">
            {/* Desktop Table View */}
            <div className="hidden md:block bg-slate-900 border border-slate-800 rounded-lg overflow-hidden shadow-xs">
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="bg-white dark:bg-slate-950 text-[11px] font-semibold text-slate-600 dark:text-slate-400 uppercase tracking-wider border-b border-slate-200 dark:border-slate-800">
                    <tr className="bg-white dark:bg-slate-950">
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Attempt Time</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Session Name</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Staff Member</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Result</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Reason / Diagnostics</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Distance</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Confidence</th>
                      <th className="py-3.5 px-4 bg-white dark:bg-slate-950 text-right">Client IP</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800 text-slate-300">
                    {verificationLogs.map((log) => (
                      <tr key={log.id} className="hover:bg-slate-800/40 transition-colors">
                        <td className="py-3 px-4 text-xs font-mono text-slate-300">
                          <div>
                            {new Date(log.attemptedAt).toLocaleDateString([], { month: 'short', day: 'numeric' })}
                          </div>
                          <div className="text-slate-500 text-[11px]">
                            {new Date(log.attemptedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
                          </div>
                        </td>
                        <td className="py-3 px-4 text-xs font-medium text-slate-200">
                          {log.sessionName || '—'}
                        </td>
                        <td className="py-3 px-4">
                          <div className="text-slate-100 font-medium">{log.staffName || 'Unknown'}</div>
                          <div className="font-mono text-xs text-blue-400">{log.staffCode || '—'}</div>
                        </td>
                        <td className="py-3 px-4">
                          {log.success ? (
                            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                              <CheckCircle2 size={12} />
                              <span>PASSED</span>
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-red-500/10 text-red-400 border border-red-500/20">
                              <AlertCircle size={12} />
                              <span>REJECTED</span>
                            </span>
                          )}
                        </td>
                        <td className="py-3 px-4 text-xs text-slate-400 max-w-xs truncate" title={log.failureReason || 'Verification successful'}>
                          {log.failureReason || 'Verification passed'}
                        </td>
                        <td className="py-3 px-4 font-mono text-xs text-slate-300">
                          {log.distanceMeters != null ? `${log.distanceMeters.toFixed(1)}m` : '—'}
                        </td>
                        <td className="py-3 px-4 font-mono text-xs text-emerald-400">
                          {log.confidenceScore != null ? `${(log.confidenceScore * 100).toFixed(1)}%` : '—'}
                        </td>
                        <td className="py-3 px-4 font-mono text-xs text-slate-400 text-right">
                          {log.ipAddress || '—'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {/* Mobile Cards for Verification Logs */}
            <div className="md:hidden space-y-3">
              {verificationLogs.map((log) => (
                <div key={log.id} className="bg-slate-900 border border-slate-800 rounded-lg p-4 space-y-2.5 shadow-xs">
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="font-medium text-slate-100 text-sm">{log.staffName || 'Unknown'}</div>
                      <div className="text-xs text-slate-500">{log.sessionName} • {log.staffCode}</div>
                    </div>
                    {log.success ? (
                      <span className="px-2 py-0.5 rounded text-[11px] font-medium bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                        PASS
                      </span>
                    ) : (
                      <span className="px-2 py-0.5 rounded text-[11px] font-medium bg-red-500/10 text-red-400 border border-red-500/20">
                        FAIL
                      </span>
                    )}
                  </div>
                  <div className="text-xs text-slate-400 bg-slate-950 p-2 rounded border border-slate-800">
                    <span className="text-slate-500">Detail: </span>
                    {log.failureReason || 'Verification passed'}
                  </div>
                  <div className="pt-2 border-t border-slate-800/80 flex items-center justify-between text-[11px] text-slate-500 font-mono">
                    <span>{new Date(log.attemptedAt).toLocaleTimeString()}</span>
                    <span>Dist: {log.distanceMeters != null ? `${log.distanceMeters.toFixed(1)}m` : '—'}</span>
                    <span>Conf: {log.confidenceScore != null ? `${(log.confidenceScore * 100).toFixed(0)}%` : '—'}</span>
                  </div>
                </div>
              ))}
            </div>

            {/* Verification Logs Pagination */}
            <Pagination
              currentPage={page - 1}
              totalPages={Math.max(1, Math.ceil(totalVerificationLogs / pageSize))}
              totalElements={totalVerificationLogs}
              pageSize={pageSize}
              onPageChange={(zeroIdx) => setPage(zeroIdx + 1)}
            />
          </div>
        )
      )}

      {/* Manual Correction Modal */}
      {showCorrectionModal && selectedRecord && (
        <div 
          className="fixed inset-0 z-50 overflow-y-auto bg-slate-950/80 backdrop-blur-xs flex items-start sm:items-center justify-center p-3 sm:p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="relative w-full max-w-md my-4 max-h-[90vh] overflow-y-auto bg-slate-900 border border-slate-800 rounded-xl p-4 sm:p-6 shadow-xl space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-slate-800">
              <div className="flex items-center gap-2">
                <Edit3 size={18} className="text-blue-500" />
                <h3 className="text-base font-semibold text-slate-100">Manual Attendance Override</h3>
              </div>
              <button
                type="button"
                onClick={() => setShowCorrectionModal(false)}
                className="text-slate-400 hover:text-slate-200 p-1 rounded-md"
              >
                <X size={18} />
              </button>
            </div>

            <p className="text-xs text-slate-400 leading-relaxed">
              Updating record for <span className="text-slate-200 font-medium">{selectedRecord.staffName} ({selectedRecord.staffCode})</span>. All modifications are logged in the audit trail.
            </p>

            <form onSubmit={handleSaveCorrection} className="space-y-3.5 text-xs">
              <div>
                <label className="block text-slate-300 font-medium mb-1">New Attendance Status</label>
                <select
                  value={newStatus}
                  onChange={(e) => setNewStatus(e.target.value)}
                  className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                >
                  <option value="PRESENT">PRESENT</option>
                  <option value="MANUALLY_VERIFIED">MANUALLY_VERIFIED</option>
                  <option value="EXCUSED">EXCUSED (Official Leave / Duty)</option>
                  <option value="ABSENT">ABSENT</option>
                </select>
              </div>

              <div>
                <label className="block text-slate-300 font-medium mb-1">Audit Justification</label>
                <textarea
                  required
                  rows={3}
                  value={correctionReason}
                  onChange={(e) => setCorrectionReason(e.target.value)}
                  placeholder="State the reason or authorization for this attendance change..."
                  className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                />
              </div>

              <div className="pt-3 border-t border-slate-800 flex items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowCorrectionModal(false)}
                  className="px-3 py-2 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-300 font-medium transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submittingCorrection}
                  className="px-4 py-2 rounded-md bg-blue-600 hover:bg-blue-500 text-white font-medium disabled:opacity-50 transition-colors shadow-xs"
                >
                  {submittingCorrection ? 'Saving...' : 'Apply Correction'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
