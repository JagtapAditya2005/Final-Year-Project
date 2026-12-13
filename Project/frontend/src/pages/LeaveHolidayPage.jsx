import React, { useState, useEffect, useCallback } from 'react';
import { api } from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { StatusBadge } from '../components/StatusBadge';
import { CardSkeleton } from '../components/Skeleton';
import {
  Calendar,
  Briefcase,
  Check,
  X,
  Plus,
  Trash2,
  Clock,
  CheckCircle2,
  RefreshCw,
} from 'lucide-react';

export const LeaveHolidayPage = () => {
  const { user, canManageSessions, isAdmin } = useAuth();
  const toast = useToast();

  const [activeTab, setActiveTab] = useState(canManageSessions ? 'approvals' : 'my_leaves');
  const [loading, setLoading] = useState(true);

  const [leaveTypes, setLeaveTypes] = useState([]);
  const [balances, setBalances] = useState([]);
  const [myLeaves, setMyLeaves] = useState([]);
  const [myOnDuty, setMyOnDuty] = useState([]);
  const [holidays, setHolidays] = useState([]);

  // Admin / Teacher review queues
  const [allLeaves, setAllLeaves] = useState([]);
  const [allOnDuty, setAllOnDuty] = useState([]);
  const [reviewRemarks, setReviewRemarks] = useState('');

  // Staff Leave form
  const [leaveForm, setLeaveForm] = useState({
    leaveTypeCode: 'CL',
    startDate: new Date().toISOString().slice(0, 10),
    endDate: new Date().toISOString().slice(0, 10),
    halfDay: false,
    halfDaySession: 'FIRST_HALF',
    reason: '',
  });
  const [submittingLeave, setSubmittingLeave] = useState(false);

  // Staff On-Duty form
  const [odForm, setOdForm] = useState({
    dutyDate: new Date().toISOString().slice(0, 10),
    endDate: new Date().toISOString().slice(0, 10),
    locationName: '',
    purpose: '',
    remarks: '',
  });
  const [submittingOd, setSubmittingOd] = useState(false);

  // Admin Add Holiday form
  const [holidayForm, setHolidayForm] = useState({
    holidayDate: '',
    name: '',
    holidayType: 'INSTITUTIONAL',
    description: '',
  });
  const [savingHoliday, setSavingHoliday] = useState(false);

  const hasStaffProfile = Boolean(user?.staffProfileId || user?.staffCode);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const requests = [
        api.leaves.getTypes().catch(() => ({ data: [] })),
        api.holidays.getAll().catch(() => ({ data: [] })),
      ];
      if (hasStaffProfile) {
        requests.push(api.leaves.getMyBalances().catch(() => ({ data: [] })));
        requests.push(api.leaves.getMine().catch(() => ({ data: [] })));
        requests.push(api.onDuty.getMine().catch(() => ({ data: [] })));
      }
      if (canManageSessions) {
        requests.push(api.leaves.getAll().catch(() => ({ data: [] })));
        requests.push(api.onDuty.getAll().catch(() => ({ data: [] })));
      }

      const results = await Promise.all(requests);
      let idx = 0;
      setLeaveTypes(results[idx++]?.data || []);
      setHolidays(results[idx++]?.data || []);
      if (hasStaffProfile) {
        setBalances(results[idx++]?.data || []);
        setMyLeaves(results[idx++]?.data || []);
        setMyOnDuty(results[idx++]?.data || []);
      }
      if (canManageSessions) {
        setAllLeaves(results[idx++]?.data || []);
        setAllOnDuty(results[idx++]?.data || []);
      }
    } catch (err) {
      toast.error('Load Error', err.message || 'Failed to load leave and holiday data');
    } finally {
      setLoading(false);
    }
  }, [canManageSessions, hasStaffProfile, toast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleApplyLeave = async (e) => {
    e.preventDefault();
    setSubmittingLeave(true);
    try {
      await api.leaves.apply({
        ...leaveForm,
        endDate: leaveForm.halfDay ? leaveForm.startDate : leaveForm.endDate,
      });
      toast.success('Leave Applied', 'Your leave application has been submitted.');
      setLeaveForm((prev) => ({ ...prev, reason: '' }));
      loadData();
    } catch (err) {
      toast.error('Leave Error', err.message || 'Could not apply leave');
    } finally {
      setSubmittingLeave(false);
    }
  };

  const handleApplyOnDuty = async (e) => {
    e.preventDefault();
    setSubmittingOd(true);
    try {
      await api.onDuty.apply(odForm);
      toast.success('On-Duty Applied', 'Your on-duty request has been submitted.');
      setOdForm((prev) => ({ ...prev, purpose: '', locationName: '', remarks: '' }));
      loadData();
    } catch (err) {
      toast.error('On-Duty Error', err.message || 'Could not apply on-duty');
    } finally {
      setSubmittingOd(false);
    }
  };

  const handleDecideLeave = async (id, approve) => {
    try {
      await api.leaves.decide(id, approve, reviewRemarks || (approve ? 'Approved' : 'Rejected'));
      toast.success(approve ? 'Leave Approved' : 'Leave Rejected', `Leave request #${id} updated.`);
      setReviewRemarks('');
      loadData();
    } catch (err) {
      toast.error('Action Failed', err.message || 'Could not process leave decision');
    }
  };

  const handleDecideOnDuty = async (id, approve) => {
    try {
      await api.onDuty.decide(id, approve, reviewRemarks || (approve ? 'Approved' : 'Rejected'));
      toast.success(approve ? 'On-Duty Approved' : 'On-Duty Rejected', `On-duty request #${id} updated.`);
      setReviewRemarks('');
      loadData();
    } catch (err) {
      toast.error('Action Failed', err.message || 'Could not process on-duty decision');
    }
  };

  const handleAddHoliday = async (e) => {
    e.preventDefault();
    setSavingHoliday(true);
    try {
      await api.holidays.create(holidayForm);
      toast.success('Holiday Added', `${holidayForm.name} added to institutional calendar.`);
      setHolidayForm({ holidayDate: '', name: '', holidayType: 'INSTITUTIONAL', description: '' });
      loadData();
    } catch (err) {
      toast.error('Holiday Error', err.message || 'Could not save holiday');
    } finally {
      setSavingHoliday(false);
    }
  };

  const handleDeleteHoliday = async (id) => {
    try {
      await api.holidays.remove(id);
      toast.success('Holiday Removed', 'Holiday entry deleted from calendar.');
      loadData();
    } catch (err) {
      toast.error('Delete Error', err.message || 'Failed to delete holiday');
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
            Leaves, On-Duty & Holidays
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Apply for casual/sick/half-day leave, official on-duty, and view the holiday calendar.
          </p>
        </div>

        <button
          type="button"
          onClick={loadData}
          disabled={loading}
          className="inline-flex items-center gap-2 px-4 py-2 text-sm font-medium rounded-lg border border-slate-700 bg-slate-800 text-slate-200 cursor-pointer"
        >
          <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Tabs */}
      <div className="flex flex-wrap gap-2 border-b border-slate-800 pb-3">
        {hasStaffProfile && (
          <button
            type="button"
            onClick={() => setActiveTab('my_leaves')}
            className={`px-4 py-2 rounded-lg text-sm font-medium cursor-pointer ${
              activeTab === 'my_leaves'
                ? 'bg-blue-600 text-white'
                : 'bg-slate-900 text-slate-300 border border-slate-800'
            }`}
          >
            Apply & My Requests
          </button>
        )}
        {canManageSessions && (
          <button
            type="button"
            onClick={() => setActiveTab('approvals')}
            className={`px-4 py-2 rounded-lg text-sm font-medium cursor-pointer ${
              activeTab === 'approvals'
                ? 'bg-blue-600 text-white'
                : 'bg-slate-900 text-slate-300 border border-slate-800'
            }`}
          >
            Approvals Queue ({allLeaves.filter((l) => l.status === 'PENDING').length + allOnDuty.filter((o) => o.status === 'PENDING').length})
          </button>
        )}
        <button
          type="button"
          onClick={() => setActiveTab('holidays')}
          className={`px-4 py-2 rounded-lg text-sm font-medium cursor-pointer ${
            activeTab === 'holidays'
              ? 'bg-blue-600 text-white'
              : 'bg-slate-900 text-slate-300 border border-slate-800'
          }`}
        >
          Holiday Calendar ({holidays.length})
        </button>
      </div>

      {loading ? (
        <CardSkeleton count={3} />
      ) : (
        <>
          {/* TAB 1: STAFF APPLY & HISTORY */}
          {activeTab === 'my_leaves' && hasStaffProfile && (
            <div className="space-y-6">
              {/* Leave Balances */}
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
                {balances.map((b) => (
                  <div key={b.id} className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2 shadow-xs">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-semibold text-slate-300">{b.leaveTypeName}</span>
                      <span className="font-mono text-xs px-2 py-0.5 rounded bg-blue-500/10 text-blue-500 border border-blue-500/20">
                        {b.leaveTypeCode}
                      </span>
                    </div>
                    <div className="text-2xl font-bold font-mono text-slate-100">
                      {b.remainingDays} <span className="text-xs font-normal text-slate-400">days left</span>
                    </div>
                    <div className="text-[11px] text-slate-400 flex justify-between">
                      <span>Allocated: {b.allocatedDays}</span>
                      <span>Used: {b.usedDays}</span>
                    </div>
                  </div>
                ))}
              </div>

              {/* Apply Forms Grid */}
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                {/* Leave Application */}
                <form
                  onSubmit={handleApplyLeave}
                  className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4 shadow-xs"
                >
                  <div className="flex items-center gap-2 pb-3 border-b border-slate-800">
                    <Calendar size={18} className="text-blue-500" />
                    <h2 className="text-base font-semibold text-slate-100">Apply for Leave</h2>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">Leave Type</label>
                      <select
                        value={leaveForm.leaveTypeCode}
                        onChange={(e) => setLeaveForm({ ...leaveForm, leaveTypeCode: e.target.value })}
                        className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                      >
                        {leaveTypes.map((lt) => (
                          <option key={lt.code} value={lt.code}>
                            {lt.name} ({lt.code})
                          </option>
                        ))}
                      </select>
                    </div>
                    <div className="flex items-end pb-2">
                      <label className="flex items-center gap-2 text-slate-200 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={leaveForm.halfDay}
                          onChange={(e) => setLeaveForm({ ...leaveForm, halfDay: e.target.checked })}
                          className="accent-blue-600"
                        />
                        <span>Half-Day Leave</span>
                      </label>
                    </div>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">Start Date</label>
                      <input
                        type="date"
                        required
                        value={leaveForm.startDate}
                        onChange={(e) => setLeaveForm({ ...leaveForm, startDate: e.target.value })}
                        className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                      />
                    </div>
                    {leaveForm.halfDay ? (
                      <div>
                        <label className="block text-slate-300 font-medium mb-1">Session</label>
                        <select
                          value={leaveForm.halfDaySession}
                          onChange={(e) => setLeaveForm({ ...leaveForm, halfDaySession: e.target.value })}
                          className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                        >
                          <option value="FIRST_HALF">First Half (Morning)</option>
                          <option value="SECOND_HALF">Second Half (Afternoon)</option>
                        </select>
                      </div>
                    ) : (
                      <div>
                        <label className="block text-slate-300 font-medium mb-1">End Date</label>
                        <input
                          type="date"
                          required
                          value={leaveForm.endDate}
                          onChange={(e) => setLeaveForm({ ...leaveForm, endDate: e.target.value })}
                          className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                        />
                      </div>
                    )}
                  </div>

                  <div className="text-xs">
                    <label className="block text-slate-300 font-medium mb-1">Reason</label>
                    <textarea
                      required
                      rows={2}
                      value={leaveForm.reason}
                      onChange={(e) => setLeaveForm({ ...leaveForm, reason: e.target.value })}
                      placeholder="Brief reason for leave..."
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                  </div>

                  <button
                    type="submit"
                    disabled={submittingLeave}
                    className="w-full py-2.5 px-4 bg-blue-600 hover:bg-blue-500 text-white rounded-lg text-sm font-semibold disabled:opacity-50 cursor-pointer"
                  >
                    {submittingLeave ? 'Submitting...' : 'Submit Leave Application'}
                  </button>
                </form>

                {/* On-Duty Application */}
                <form
                  onSubmit={handleApplyOnDuty}
                  className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4 shadow-xs"
                >
                  <div className="flex items-center gap-2 pb-3 border-b border-slate-800">
                    <Briefcase size={18} className="text-indigo-500" />
                    <h2 className="text-base font-semibold text-slate-100">Apply for On-Duty</h2>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">Duty Start Date</label>
                      <input
                        type="date"
                        required
                        value={odForm.dutyDate}
                        onChange={(e) => setOdForm({ ...odForm, dutyDate: e.target.value })}
                        className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                      />
                    </div>
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">Duty End Date</label>
                      <input
                        type="date"
                        required
                        value={odForm.endDate}
                        onChange={(e) => setOdForm({ ...odForm, endDate: e.target.value })}
                        className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                      />
                    </div>
                  </div>

                  <div className="text-xs">
                    <label className="block text-slate-300 font-medium mb-1">Visit Location / Venue</label>
                    <input
                      type="text"
                      value={odForm.locationName}
                      onChange={(e) => setOdForm({ ...odForm, locationName: e.target.value })}
                      placeholder="e.g. University Examination Cell"
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                  </div>

                  <div className="text-xs">
                    <label className="block text-slate-300 font-medium mb-1">Purpose</label>
                    <textarea
                      required
                      rows={2}
                      value={odForm.purpose}
                      onChange={(e) => setOdForm({ ...odForm, purpose: e.target.value })}
                      placeholder="Official duty details..."
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                  </div>

                  <button
                    type="submit"
                    disabled={submittingOd}
                    className="w-full py-2.5 px-4 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-sm font-semibold disabled:opacity-50 cursor-pointer"
                  >
                    {submittingOd ? 'Submitting...' : 'Submit On-Duty Request'}
                  </button>
                </form>
              </div>

              {/* My Histories */}
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3">
                  <h3 className="text-sm font-semibold text-slate-100">My Leave History</h3>
                  {myLeaves.length === 0 ? (
                    <p className="text-xs text-slate-400">No leave requests submitted yet.</p>
                  ) : (
                    <div className="space-y-2">
                      {myLeaves.map((l) => (
                        <div key={l.id} className="p-3 rounded-lg bg-slate-950 border border-slate-800 flex flex-wrap items-start justify-between gap-2 text-xs">
                          <div className="min-w-0 flex-1">
                            <div className="font-semibold text-slate-100 break-words">
                              {l.leaveTypeName} • {l.startDate} to {l.endDate} ({l.totalDays}d)
                            </div>
                            <div className="text-slate-400 mt-0.5 break-words">{l.reason}</div>
                          </div>
                          <div className="shrink-0">
                            <StatusBadge status={l.status} size="sm" />
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3">
                  <h3 className="text-sm font-semibold text-slate-100">My On-Duty History</h3>
                  {myOnDuty.length === 0 ? (
                    <p className="text-xs text-slate-400">No on-duty requests submitted yet.</p>
                  ) : (
                    <div className="space-y-2">
                      {myOnDuty.map((od) => (
                        <div key={od.id} className="p-3 rounded-lg bg-slate-950 border border-slate-800 flex flex-wrap items-start justify-between gap-2 text-xs">
                          <div className="min-w-0 flex-1">
                            <div className="font-semibold text-slate-100 break-words">
                              {od.dutyDate} to {od.endDate} {od.locationName ? `• ${od.locationName}` : ''}
                            </div>
                            <div className="text-slate-400 mt-0.5 break-words">{od.purpose}</div>
                          </div>
                          <div className="shrink-0">
                            <StatusBadge status={od.status} size="sm" />
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* TAB 2: ADMIN / TEACHER APPROVALS */}
          {activeTab === 'approvals' && canManageSessions && (
            <div className="space-y-6">
              <div className="bg-slate-900 border border-slate-800 rounded-xl p-4 flex flex-col sm:flex-row items-center gap-3 text-xs">
                <span className="font-semibold text-slate-200 shrink-0">Optional Review Remarks:</span>
                <input
                  type="text"
                  value={reviewRemarks}
                  onChange={(e) => setReviewRemarks(e.target.value)}
                  placeholder="Enter optional remarks applied when approving or rejecting..."
                  className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                />
              </div>

              <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                {/* Leave Queue */}
                <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3">
                  <h2 className="text-base font-semibold text-slate-100 flex items-center gap-2">
                    <Clock size={16} className="text-blue-500" />
                    <span>Leave Requests ({allLeaves.length})</span>
                  </h2>
                  {allLeaves.length === 0 ? (
                    <p className="text-xs text-slate-400">No leave requests found.</p>
                  ) : (
                    <div className="space-y-2.5">
                      {allLeaves.map((l) => (
                        <div key={l.id} className="p-3.5 rounded-lg bg-slate-950 border border-slate-800 space-y-2 text-xs">
                          <div className="flex flex-wrap items-start justify-between gap-2">
                            <div className="min-w-0 flex-1">
                              <span className="font-semibold text-slate-100 break-words">{l.staffName}</span>{' '}
                              <span className="font-mono text-blue-500">({l.staffCode})</span>
                              <p className="text-slate-400 mt-0.5 break-words">
                                {l.leaveTypeName} • {l.startDate} to {l.endDate} ({l.totalDays}d)
                              </p>
                              <p className="text-slate-300 mt-1 break-words">{l.reason}</p>
                            </div>
                            <div className="shrink-0">
                              <StatusBadge status={l.status} size="sm" />
                            </div>
                          </div>
                          {l.status === 'PENDING' && (
                            <div className="flex flex-wrap gap-2 pt-1">
                              <button
                                type="button"
                                onClick={() => handleDecideLeave(l.id, true)}
                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-emerald-600 hover:bg-emerald-500 text-white font-semibold cursor-pointer"
                              >
                                <Check size={13} /> Approve
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDecideLeave(l.id, false)}
                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-red-600 hover:bg-red-500 text-white font-semibold cursor-pointer"
                              >
                                <X size={13} /> Reject
                              </button>
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                {/* On-Duty Queue */}
                <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3">
                  <h2 className="text-base font-semibold text-slate-100 flex items-center gap-2">
                    <CheckCircle2 size={16} className="text-indigo-500" />
                    <span>On-Duty Requests ({allOnDuty.length})</span>
                  </h2>
                  {allOnDuty.length === 0 ? (
                    <p className="text-xs text-slate-400">No on-duty requests found.</p>
                  ) : (
                    <div className="space-y-2.5">
                      {allOnDuty.map((od) => (
                        <div key={od.id} className="p-3.5 rounded-lg bg-slate-950 border border-slate-800 space-y-2 text-xs">
                          <div className="flex flex-wrap items-start justify-between gap-2">
                            <div className="min-w-0 flex-1">
                              <span className="font-semibold text-slate-100 break-words">{od.staffName}</span>{' '}
                              <span className="font-mono text-blue-500">({od.staffCode})</span>
                              <p className="text-slate-400 mt-0.5 break-words">
                                {od.dutyDate} to {od.endDate} {od.locationName ? `• ${od.locationName}` : ''}
                              </p>
                              <p className="text-slate-300 mt-1 break-words">{od.purpose}</p>
                            </div>
                            <div className="shrink-0">
                              <StatusBadge status={od.status} size="sm" />
                            </div>
                          </div>
                          {od.status === 'PENDING' && (
                            <div className="flex flex-wrap gap-2 pt-1">
                              <button
                                type="button"
                                onClick={() => handleDecideOnDuty(od.id, true)}
                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-emerald-600 hover:bg-emerald-500 text-white font-semibold cursor-pointer"
                              >
                                <Check size={13} /> Approve
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDecideOnDuty(od.id, false)}
                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-red-600 hover:bg-red-500 text-white font-semibold cursor-pointer"
                              >
                                <X size={13} /> Reject
                              </button>
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* TAB 3: HOLIDAY CALENDAR */}
          {activeTab === 'holidays' && (
            <div className="space-y-6">
              {isAdmin && (
                <form
                  onSubmit={handleAddHoliday}
                  className="bg-slate-900 border border-slate-800 rounded-xl p-5 grid grid-cols-1 sm:grid-cols-5 gap-3 items-end text-xs"
                >
                  <div>
                    <label className="block text-slate-300 font-medium mb-1">Date</label>
                    <input
                      type="date"
                      required
                      value={holidayForm.holidayDate}
                      onChange={(e) => setHolidayForm({ ...holidayForm, holidayDate: e.target.value })}
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="block text-slate-300 font-medium mb-1">Holiday Name</label>
                    <input
                      type="text"
                      required
                      value={holidayForm.name}
                      onChange={(e) => setHolidayForm({ ...holidayForm, name: e.target.value })}
                      placeholder="e.g. Republic Day"
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                  </div>
                  <div>
                    <label className="block text-slate-300 font-medium mb-1">Type</label>
                    <select
                      value={holidayForm.holidayType}
                      onChange={(e) => setHolidayForm({ ...holidayForm, holidayType: e.target.value })}
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    >
                      <option value="NATIONAL">National</option>
                      <option value="INSTITUTIONAL">Institutional</option>
                      <option value="OPTIONAL">Optional</option>
                    </select>
                  </div>
                  <button
                    type="submit"
                    disabled={savingHoliday}
                    className="inline-flex items-center justify-center gap-1.5 py-2 px-4 bg-blue-600 hover:bg-blue-500 text-white rounded-lg font-semibold cursor-pointer"
                  >
                    <Plus size={14} /> Add Holiday
                  </button>
                </form>
              )}

              <div className="hidden md:block bg-slate-900 border border-slate-800 rounded-xl overflow-hidden shadow-xs">
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-slate-950 text-slate-400 uppercase border-b border-slate-800">
                      <tr>
                        <th className="py-3 px-4">Date</th>
                        <th className="py-3 px-4">Holiday Name</th>
                        <th className="py-3 px-4">Type</th>
                        <th className="py-3 px-4">Description</th>
                        {isAdmin && <th className="py-3 px-4 text-right">Action</th>}
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800">
                      {holidays.length === 0 ? (
                        <tr>
                          <td colSpan={isAdmin ? 5 : 4} className="py-6 text-center text-slate-400">
                            No holidays configured in the calendar yet.
                          </td>
                        </tr>
                      ) : (
                        holidays.map((h) => (
                          <tr key={h.id}>
                            <td className="py-3 px-4 font-mono text-slate-200">{h.holidayDate}</td>
                            <td className="py-3 px-4 font-semibold text-slate-100">{h.name}</td>
                            <td className="py-3 px-4">
                              <span className="px-2 py-0.5 rounded bg-blue-500/10 text-blue-500 border border-blue-500/20">
                                {h.holidayType}
                              </span>
                            </td>
                            <td className="py-3 px-4 text-slate-400">{h.description || '—'}</td>
                            {isAdmin && (
                              <td className="py-3 px-4 text-right">
                                <button
                                  type="button"
                                  onClick={() => handleDeleteHoliday(h.id)}
                                  className="inline-flex items-center gap-1 text-red-500 hover:underline cursor-pointer"
                                >
                                  <Trash2 size={13} /> Delete
                                </button>
                              </td>
                            )}
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                </div>
              </div>

              {/* Mobile Holiday Cards */}
              <div className="md:hidden space-y-2.5 text-xs">
                {holidays.length === 0 ? (
                  <div className="bg-slate-900 border border-slate-800 rounded-xl p-6 text-center text-slate-400">
                    No holidays configured in the calendar yet.
                  </div>
                ) : (
                  holidays.map((h) => (
                    <div key={h.id} className="bg-slate-900 border border-slate-800 rounded-xl p-4 space-y-2 shadow-xs">
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div className="min-w-0 flex-1">
                          <div className="font-mono text-[11px] text-slate-400">{h.holidayDate}</div>
                          <div className="font-semibold text-sm text-slate-100 break-words mt-0.5">{h.name}</div>
                        </div>
                        <span className="px-2 py-0.5 rounded bg-blue-500/10 text-blue-500 border border-blue-500/20 shrink-0">
                          {h.holidayType}
                        </span>
                      </div>
                      {h.description && <p className="text-slate-400 break-words">{h.description}</p>}
                      {isAdmin && (
                        <div className="pt-2 border-t border-slate-800 flex justify-end">
                          <button
                            type="button"
                            onClick={() => handleDeleteHoliday(h.id)}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md text-red-500 hover:bg-red-500/10 cursor-pointer"
                          >
                            <Trash2 size={13} /> Delete
                          </button>
                        </div>
                      )}
                    </div>
                  ))
                )}
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
};
