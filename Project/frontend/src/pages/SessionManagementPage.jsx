import React, { useState, useEffect, useRef } from 'react';
import { api } from '../services/api';
import { StatusBadge } from '../components/StatusBadge';
import { TableSkeleton } from '../components/Skeleton';
import { EmptyState } from '../components/EmptyState';
import { ConfirmationDialog } from '../components/ConfirmationDialog';
import { useToast } from '../context/ToastContext';
import { acquireBestGpsReading } from '../utils/geolocation';
import { 
  Calendar, 
  Plus, 
  Clock, 
  MapPin, 
  Users, 
  Crosshair, 
  X,
  Radio,
  Building,
  AlertTriangle,
  RotateCw
} from 'lucide-react';

export const SessionManagementPage = () => {
  const toast = useToast();
  const [sessions, setSessions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);

  // Close session confirmation state
  const [confirmDialog, setConfirmDialog] = useState({
    isOpen: false,
    sessionId: null,
    sessionName: '',
  });

  // New Session Form State
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [department, setDepartment] = useState('');
  const [departmentsList, setDepartmentsList] = useState([]);
  const [startTime, setStartTime] = useState('');
  const [endTime, setEndTime] = useState('');
  const [centerLat, setCenterLat] = useState('18.520430');
  const [centerLon, setCenterLon] = useState('73.856744');
  const [locationCapturedAt, setLocationCapturedAt] = useState(null);
  const [gpsLoading, setGpsLoading] = useState(false);
  const [gpsStatus, setGpsStatus] = useState('');
  const [radiusMeters, setRadiusMeters] = useState(250);
  const [submitting, setSubmitting] = useState(false);
  const activeGpsRef = useRef(null);

  useEffect(() => {
    fetchSessions();
    fetchDepartments();
    initDefaultTimes();
    return () => {
      if (activeGpsRef.current) {
        activeGpsRef.current.cancel();
        activeGpsRef.current = null;
      }
    };
  }, []);

  const fetchDepartments = async () => {
    try {
      const deptRes = await api.departments.getAll(true);
      if (deptRes?.success && Array.isArray(deptRes.data) && deptRes.data.length > 0) {
        setDepartmentsList(deptRes.data.map((d) => d.name));
        return;
      }
      const res = await api.sessions.getDepartments();
      if (res.success && res.data && res.data.length > 0) {
        setDepartmentsList(res.data);
      } else {
        setDepartmentsList(['Administration']);
      }
    } catch (err) {
      console.warn('Could not load departments from server:', err);
      setDepartmentsList(['Administration']);
    }
  };

  const toLocalDateTimeInput = (date) => {
    const pad = (n) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
  };

  const initDefaultTimes = () => {
    const now = new Date();
    const end = new Date(now.getTime() + 4 * 60 * 60 * 1000); // +4 hours
    setStartTime(toLocalDateTimeInput(now));
    setEndTime(toLocalDateTimeInput(end));
  };

  const fetchSessions = async () => {
    setLoading(true);
    try {
      const res = await api.sessions.getAll({ page: 0, size: 50 });
      if (res.success && res.data) {
        setSessions(res.data.content || []);
      }
    } catch (err) {
      toast.error('Session Load Error', err.message || 'Failed to fetch sessions');
    } finally {
      setLoading(false);
    }
  };

  const handleUseCurrentLocation = () => {
    if (activeGpsRef.current) {
      activeGpsRef.current.cancel();
      activeGpsRef.current = null;
    }

    setGpsLoading(true);
    setGpsStatus('Acquiring GPS...');

    const task = acquireBestGpsReading({
      onProgress: (progress) => {
        setGpsStatus(progress.statusText || 'Acquiring GPS...');
      },
    });
    activeGpsRef.current = task;

    task.promise
      .then((result) => {
        if (activeGpsRef.current !== task) return;
        activeGpsRef.current = null;
        setCenterLat(result.latitude.toFixed(6));
        setCenterLon(result.longitude.toFixed(6));
        setLocationCapturedAt(result.capturedAtIso);
        setGpsLoading(false);
        setGpsStatus('');

        toast.info(
          'GPS Locked',
          `Coordinates locked (${result.readingsCount} reading${result.readingsCount > 1 ? 's' : ''}).`
        );
      })
      .catch((err) => {
        if (err && err.code === 'CANCELLED') return;
        if (activeGpsRef.current === task) {
          activeGpsRef.current = null;
        }
        setGpsLoading(false);
        setGpsStatus('');
        toast.error('GPS Error', err?.message || 'Unable to acquire GPS coordinates.');
      });
  };

  const handleCreateSession = async (e) => {
    e.preventDefault();

    setSubmitting(true);
    try {
      const payload = {
        name,
        description,
        department: department.trim() ? department.trim() : null,
        startTime: new Date(startTime).toISOString(),
        endTime: new Date(endTime).toISOString(),
        centerLatitude: parseFloat(centerLat),
        centerLongitude: parseFloat(centerLon),
        locationCapturedAt: locationCapturedAt || null,
        permittedRadiusMeters: parseFloat(radiusMeters),
      };

      const res = await api.sessions.create(payload);
      if (res.success) {
        toast.success(
          'Session Created',
          `Attendance session "${name}" scheduled. Absent status finalizes only after the session ends.`
        );
        setShowModal(false);
        fetchSessions();
        setName('');
        setDescription('');
        setDepartment('');
        setLocationCapturedAt(null);
      }
    } catch (err) {
      toast.error('Creation Failed', err.message || 'Failed to create attendance session');
    } finally {
      setSubmitting(false);
    }
  };

  const promptCloseSession = (sessionId, sessionName) => {
    setConfirmDialog({
      isOpen: true,
      sessionId,
      sessionName,
    });
  };

  const executeCloseSession = async () => {
    const { sessionId, sessionName } = confirmDialog;
    try {
      const res = await api.sessions.close(sessionId);
      if (res.success) {
        toast.success('Session Closed', `Session "${sessionName}" has been terminated.`);
        fetchSessions();
      }
    } catch (err) {
      toast.error('Closure Error', err.message || 'Failed to close session');
    } finally {
      setConfirmDialog({ isOpen: false, sessionId: null, sessionName: '' });
    }
  };

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
            Attendance Sessions
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Configure geofenced perimeters and schedule attendance check-in windows.
          </p>
        </div>

        <button
          type="button"
          onClick={() => setShowModal(true)}
          className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-4 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-sm font-medium transition-colors shadow-xs"
        >
          <Plus size={16} />
          <span>Create Geofenced Session</span>
        </button>
      </div>

      {/* Main Content */}
      {loading ? (
        <TableSkeleton rows={4} cols={6} />
      ) : sessions.length === 0 ? (
        <EmptyState
          icon={Calendar}
          title="No attendance sessions scheduled"
          description="Create your first geofenced attendance session with GPS perimeter limits."
          actionLabel="Create First Session"
          onAction={() => setShowModal(true)}
        />
      ) : (
        <div className="space-y-4">
          {/* DESKTOP TABLE (hidden on mobile, visible on md+) */}
          <div className="hidden md:block bg-slate-900 border border-slate-800 rounded-lg overflow-hidden shadow-xs">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-white dark:bg-slate-950 text-[11px] font-semibold text-slate-600 dark:text-slate-400 uppercase tracking-wider border-b border-slate-200 dark:border-slate-800">
                  <tr className="bg-white dark:bg-slate-950">
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Session Details</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Department / Scope</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Status</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Center Coordinates</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Radius</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Time Window</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Attendees</th>
                    <th className="py-3.5 px-4 text-right bg-white dark:bg-slate-950">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800 text-slate-300">
                  {sessions.map((s) => (
                    <tr key={s.id} className="hover:bg-slate-800/40 transition-colors">
                      <td className="py-3 px-4">
                        <div className="font-medium text-slate-100">{s.name}</div>
                        {s.description && (
                          <div className="text-xs text-slate-500 mt-0.5">{s.description}</div>
                        )}
                      </td>
                      <td className="py-3 px-4 text-xs">
                        {s.department ? (
                          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-blue-500/10 text-blue-400 border border-blue-500/20">
                            <Building size={11} />
                            <span>{s.department}</span>
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-slate-800 text-slate-400 border border-slate-700">
                            All Departments
                          </span>
                        )}
                      </td>
                      <td className="py-3 px-4">
                        <StatusBadge status={s.status} size="sm" />
                      </td>
                      <td className="py-3 px-4 font-mono text-xs text-slate-400">
                        <div>{s.centerLatitude.toFixed(5)}, {s.centerLongitude.toFixed(5)}</div>
                        {s.centerAccuracyMeters != null && (
                          <div className="text-[10px] mt-0.5 text-slate-400">
                            ±{s.centerAccuracyMeters.toFixed(1)}m (info)
                          </div>
                        )}
                      </td>
                      <td className="py-3 px-4 font-mono text-xs text-blue-400 font-semibold">
                        {s.permittedRadiusMeters}m
                      </td>
                      <td className="py-3 px-4 text-xs">
                        <div className="text-slate-200">
                          {new Date(s.startTime).toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })}
                        </div>
                        <div className="text-slate-500 mt-0.5">
                          until {new Date(s.endTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                        </div>
                      </td>
                      <td className="py-3 px-4">
                        <span className="inline-flex items-center gap-1.5 text-xs text-slate-300 bg-slate-800 px-2 py-0.5 rounded border border-slate-700">
                          <Users size={12} className="text-slate-400" />
                          <span>{s.attendeesCount} present</span>
                        </span>
                      </td>
                      <td className="py-3 px-4 text-right">
                        {s.status === 'ACTIVE' && (
                          <button
                            type="button"
                            onClick={() => promptCloseSession(s.id, s.name)}
                            className="px-2.5 py-1 rounded-md text-xs font-medium text-red-400 hover:bg-red-500/10 border border-red-500/20 transition-colors"
                          >
                            Close
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* MOBILE CARDS (visible on mobile, hidden on md+) */}
          <div className="md:hidden space-y-3">
            {sessions.map((s) => (
              <div 
                key={s.id} 
                className="bg-slate-900 border border-slate-800 rounded-lg p-4 space-y-3 shadow-xs"
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <div className="flex items-center gap-1.5 flex-wrap">
                      <h3 className="text-sm font-semibold text-slate-100">{s.name}</h3>
                      {s.department ? (
                        <span className="inline-flex items-center gap-1 px-2 py-0.2 rounded-full text-[10px] font-medium bg-blue-500/10 text-blue-400 border border-blue-500/20">
                          <Building size={10} />
                          <span>{s.department}</span>
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1 px-2 py-0.2 rounded-full text-[10px] font-medium bg-slate-800 text-slate-400 border border-slate-700">
                          All Depts
                        </span>
                      )}
                    </div>
                    {s.description && (
                      <p className="text-xs text-slate-500 mt-0.5">{s.description}</p>
                    )}
                  </div>
                  <StatusBadge status={s.status} size="sm" />
                </div>

                <div className="pt-2 border-t border-slate-800/80 space-y-1.5 text-xs text-slate-400">
                  <div className="flex items-center justify-between">
                    <span className="text-slate-500">Center GPS:</span>
                    <span className="font-mono text-slate-300 text-right">
                      {s.centerLatitude.toFixed(4)}, {s.centerLongitude.toFixed(4)}
                      {s.centerAccuracyMeters != null && (
                        <span className="ml-1.5 text-[10px] text-slate-400">
                          (±{s.centerAccuracyMeters.toFixed(1)}m)
                        </span>
                      )}
                    </span>
                  </div>
                  <div className="flex items-center justify-between">
                    <span className="text-slate-500">Radius:</span>
                    <span className="font-mono text-blue-400 font-medium">{s.permittedRadiusMeters} meters</span>
                  </div>
                  <div className="flex items-center justify-between">
                    <span className="text-slate-500">Active Window:</span>
                    <span className="text-slate-300">
                      {new Date(s.startTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} - {new Date(s.endTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                    </span>
                  </div>
                </div>

                <div className="pt-2 border-t border-slate-800/80 flex items-center justify-between gap-2">
                  <span className="text-xs text-slate-400">
                    <strong className="text-emerald-400 font-mono">{s.attendeesCount}</strong> check-ins
                  </span>

                  {s.status === 'ACTIVE' && (
                    <button
                      type="button"
                      onClick={() => promptCloseSession(s.id, s.name)}
                      className="px-3 py-1.5 rounded-md text-xs font-medium text-red-400 hover:bg-red-500/10 border border-red-500/20 transition-colors"
                    >
                      Close Session
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Confirmation Dialog for Session Closure */}
      <ConfirmationDialog
        isOpen={confirmDialog.isOpen}
        title="Close Attendance Session"
        message={`Are you sure you want to end session "${confirmDialog.sessionName}"? Staff will no longer be able to submit attendance against this session window.`}
        confirmLabel="Close Session"
        cancelLabel="Keep Open"
        isDanger={true}
        onConfirm={executeCloseSession}
        onCancel={() => setConfirmDialog({ isOpen: false, sessionId: null, sessionName: '' })}
      />

      {/* Create Session Modal */}
      {showModal && (
        <div 
          className="fixed inset-0 z-50 overflow-y-auto bg-slate-950/80 backdrop-blur-xs flex items-start sm:items-center justify-center p-3 sm:p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="relative w-full max-w-lg my-4 max-h-[90vh] overflow-y-auto bg-slate-900 border border-slate-800 rounded-xl p-4 sm:p-6 shadow-xl space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-slate-800">
              <div className="flex items-center gap-2">
                <Calendar size={18} className="text-blue-500" />
                <h3 className="text-base font-semibold text-slate-100">Schedule Geofenced Session</h3>
              </div>
              <button
                type="button"
                onClick={() => setShowModal(false)}
                className="text-slate-400 hover:text-slate-200 p-1 rounded-md"
              >
                <X size={18} />
              </button>
            </div>

            <form onSubmit={handleCreateSession} className="space-y-3.5 text-xs">
              <div>
                <label className="block text-slate-300 font-medium mb-1">Session Name</label>
                <input
                  type="text"
                  required
                  placeholder="e.g. Morning Faculty Check-in"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                />
              </div>

              <div>
                <label className="block text-slate-300 font-medium mb-1">Description (Optional)</label>
                <input
                  type="text"
                  placeholder="e.g. Campus Department Buildings"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                />
              </div>

              <div>
                <div className="flex items-center justify-between mb-1">
                  <label className="block text-slate-300 font-medium">Department Scope</label>
                  <span className="text-[11px] text-blue-400 font-medium">
                    {department ? department : 'All Departments (Campus-wide)'}
                  </span>
                </div>
                <select
                  value={department}
                  onChange={(e) => setDepartment(e.target.value)}
                  className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                >
                  <option value="">All Departments (Entire Campus)</option>
                  {departmentsList.map((dept) => (
                    <option key={dept} value={dept}>
                      {dept}
                    </option>
                  ))}
                </select>
                <p className="text-[11px] text-slate-500 mt-1">
                  Members remain <strong className="text-amber-500 font-semibold">Pending Verification</strong> while the session is active, are recorded <strong className="text-emerald-500 font-semibold">PRESENT</strong> upon biometric & geofence check-in, and are finalized <strong className="text-red-500 font-semibold">ABSENT</strong> only after the session deadline passes.
                </p>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Start Time</label>
                  <input
                    type="datetime-local"
                    required
                    value={startTime}
                    onChange={(e) => setStartTime(e.target.value)}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">End Time</label>
                  <input
                    type="datetime-local"
                    required
                    value={endTime}
                    onChange={(e) => setEndTime(e.target.value)}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
              </div>

              {/* GPS Coordinates Group */}
              <div className="p-3 bg-slate-950 border border-slate-800 rounded-md space-y-2.5">
                <div className="flex items-center justify-between">
                  <span className="text-slate-300 font-medium">Perimeter Center</span>
                  <button
                    type="button"
                    onClick={handleUseCurrentLocation}
                    disabled={gpsLoading}
                    className="inline-flex items-center gap-1 text-[11px] text-blue-400 hover:text-blue-300 disabled:opacity-60"
                  >
                    {gpsLoading ? (
                      <>
                        <RotateCw size={12} className="animate-spin" />
                        <span>Acquiring GPS...</span>
                      </>
                    ) : (
                      <>
                        <Crosshair size={12} />
                        <span>{locationCapturedAt != null ? 'Refresh GPS' : 'Use My GPS'}</span>
                      </>
                    )}
                  </button>
                </div>

                {gpsLoading && gpsStatus && (
                  <p className="text-[11px] text-blue-300 bg-blue-500/10 border border-blue-500/20 rounded px-2.5 py-1.5">
                    {gpsStatus}
                  </p>
                )}

                <div className="grid grid-cols-2 gap-2">
                  <div>
                    <label className="block text-[11px] text-slate-400 mb-0.5">Latitude</label>
                    <input
                      type="number"
                      step="any"
                      required
                      value={centerLat}
                      onChange={(e) => {
                        setCenterLat(e.target.value);
                        setLocationCapturedAt(null);
                      }}
                      className="w-full font-mono bg-slate-900 border border-slate-700 rounded-md px-2.5 py-1.5 text-slate-100"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] text-slate-400 mb-0.5">Longitude</label>
                    <input
                      type="number"
                      step="any"
                      required
                      value={centerLon}
                      onChange={(e) => {
                        setCenterLon(e.target.value);
                        setLocationCapturedAt(null);
                      }}
                      className="w-full font-mono bg-slate-900 border border-slate-700 rounded-md px-2.5 py-1.5 text-slate-100"
                    />
                  </div>
                </div>
              </div>

              {/* Radius Configuration */}
              <div>
                <div className="flex justify-between items-center mb-1">
                  <label className="text-slate-300 font-medium">Allowed Perimeter Radius</label>
                  <span className="font-mono text-blue-400 font-semibold">{radiusMeters}m</span>
                </div>
                <input
                  type="range"
                  min="25"
                  max="1000"
                  step="25"
                  value={radiusMeters}
                  onChange={(e) => setRadiusMeters(Number(e.target.value))}
                  className="w-full accent-blue-600 mb-2"
                />
                <div className="grid grid-cols-4 gap-1.5">
                  {[50, 100, 250, 500].map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => setRadiusMeters(preset)}
                      className={`py-1 text-center rounded border transition-colors ${
                        radiusMeters === preset
                          ? 'bg-blue-600/20 text-blue-400 border-blue-500/30'
                          : 'bg-slate-950 text-slate-400 border-slate-800 hover:border-slate-700'
                      }`}
                    >
                      {preset}m
                    </button>
                  ))}
                </div>
              </div>

              <div className="pt-3 border-t border-slate-800 flex items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowModal(false)}
                  className="px-3 py-2 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-300 font-medium transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submitting}
                  className="px-4 py-2 rounded-md bg-blue-600 hover:bg-blue-500 text-white font-medium disabled:opacity-50 transition-colors shadow-xs"
                >
                  {submitting ? 'Creating...' : 'Schedule Session'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
