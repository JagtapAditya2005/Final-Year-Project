import React, { useState, useEffect, useCallback } from 'react';
import { api } from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { StatusBadge } from '../components/StatusBadge';
import { CardSkeleton } from '../components/Skeleton';
import {
  DollarSign,
  Sliders,
  Building2,
  ClipboardCheck,
  Activity,
  Check,
  X,
  Plus,
  RefreshCw,
  Calculator,
} from 'lucide-react';

export const AdminOperationsPage = () => {
  const { canManageSessions, isAdmin } = useAuth();
  const toast = useToast();

  const [activeTab, setActiveTab] = useState(canManageSessions ? 'corrections' : 'my_salary');
  const [loading, setLoading] = useState(true);

  // Staff Personal Salary
  const [myDeductions, setMyDeductions] = useState([]);

  // Admin/Teacher Corrections
  const [corrections, setCorrections] = useState([]);

  // Salary Structures & Deductions
  const [structures, setStructures] = useState([]);
  const [deductions, setDeductions] = useState([]);
  const [periodYear, setPeriodYear] = useState(new Date().getFullYear());
  const [periodMonth, setPeriodMonth] = useState(new Date().getMonth() + 1);
  const [calculating, setCalculating] = useState(false);
  const [editingSalary, setEditingSalary] = useState({
    staffId: '',
    monthlyBasicSalary: '',
    allowances: '0',
  });

  // Policy Config
  const [policy, setPolicy] = useState(null);
  const [savingPolicy, setSavingPolicy] = useState(false);

  // Departments & Designations
  const [departments, setDepartments] = useState([]);
  const [designations, setDesignations] = useState([]);
  const [deptForm, setDeptForm] = useState({ code: '', name: '', description: '' });
  const [desigForm, setDesigForm] = useState({ code: '', name: '', description: '' });

  // Performance Timings
  const [perfData, setPerfData] = useState(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      if (!canManageSessions) {
        const res = await api.salary.getMyDeductions().catch(() => ({ data: [] }));
        setMyDeductions(res?.data || []);
      } else {
        const [corrRes, structRes, dedRes, polRes, deptRes, desigRes, perfRes] = await Promise.all([
          api.corrections.getAll().catch(() => ({ data: [] })),
          api.salary.getStructures().catch(() => ({ data: [] })),
          api.salary.getDeductions(periodYear, periodMonth).catch(() => ({ data: [] })),
          api.policies.getActive().catch(() => ({ data: null })),
          api.departments.getAll(false).catch(() => ({ data: [] })),
          api.designations.getAll(false).catch(() => ({ data: [] })),
          api.performance.getTimings().catch(() => ({ data: null })),
        ]);
        setCorrections(corrRes?.data || []);
        setStructures(structRes?.data || []);
        setDeductions(dedRes?.data || []);
        setPolicy(polRes?.data || null);
        setDepartments(deptRes?.data || []);
        setDesignations(desigRes?.data || []);
        setPerfData(perfRes?.data || null);
      }
    } catch (err) {
      toast.error('Load Error', err.message || 'Failed to load operations data');
    } finally {
      setLoading(false);
    }
  }, [canManageSessions, periodMonth, periodYear, toast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleDecideCorrection = async (id, approve) => {
    try {
      await api.corrections.decide(id, approve, approve ? 'Approved' : 'Rejected');
      toast.success(
        approve ? 'Correction Approved' : 'Correction Rejected',
        `Attendance correction #${id} processed.`
      );
      loadData();
    } catch (err) {
      toast.error('Error', err.message || 'Failed to process correction');
    }
  };

  const handleSaveSalaryStructure = async (e) => {
    e.preventDefault();
    if (!editingSalary.staffId) return;
    try {
      await api.salary.updateStructure(editingSalary.staffId, {
        monthlyBasicSalary: Number(editingSalary.monthlyBasicSalary),
        allowances: Number(editingSalary.allowances || 0),
      });
      toast.success('Salary Structure Updated', 'Staff salary configuration saved.');
      setEditingSalary({ staffId: '', monthlyBasicSalary: '', allowances: '0' });
      loadData();
    } catch (err) {
      toast.error('Save Error', err.message || 'Could not update salary structure');
    }
  };

  const handleCalculateMonthly = async () => {
    setCalculating(true);
    try {
      const res = await api.salary.calculate(periodYear, periodMonth);
      setDeductions(res?.data || []);
      toast.success('Payroll Calculated', `Calculated deductions for ${periodYear}-${String(periodMonth).padStart(2, '0')}.`);
    } catch (err) {
      toast.error('Calculation Error', err.message || 'Failed to calculate monthly salary deductions');
    } finally {
      setCalculating(false);
    }
  };

  const handleSavePolicy = async (e) => {
    e.preventDefault();
    if (!policy) return;
    setSavingPolicy(true);
    try {
      const res = await api.policies.update(policy);
      setPolicy(res?.data || policy);
      toast.success('Policy Updated', 'Attendance & salary deduction policy rules saved.');
    } catch (err) {
      toast.error('Policy Error', err.message || 'Failed to update policy');
    } finally {
      setSavingPolicy(false);
    }
  };

  const handleAddDepartment = async (e) => {
    e.preventDefault();
    try {
      await api.departments.create(deptForm);
      toast.success('Department Added', `${deptForm.name} created.`);
      setDeptForm({ code: '', name: '', description: '' });
      loadData();
    } catch (err) {
      toast.error('Error', err.message || 'Could not create department');
    }
  };

  const handleAddDesignation = async (e) => {
    e.preventDefault();
    try {
      await api.designations.create(desigForm);
      toast.success('Designation Added', `${desigForm.name} created.`);
      setDesigForm({ code: '', name: '', description: '' });
      loadData();
    } catch (err) {
      toast.error('Error', err.message || 'Could not create designation');
    }
  };

  if (!canManageSessions) {
    return (
      <div className="space-y-6">
        <div className="pb-4 border-b border-slate-800">
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
            My Salary & Deductions
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Monthly payroll summaries, attendance-linked deductions, and net payable breakdown.
          </p>
        </div>

        {loading ? (
          <CardSkeleton count={2} />
        ) : myDeductions.length === 0 ? (
          <div className="bg-slate-900 border border-slate-800 rounded-xl p-8 text-center text-sm text-slate-400">
            No monthly salary deduction statements generated for your account yet.
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {myDeductions.map((d) => (
              <div key={d.id} className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3 shadow-xs">
                <div className="flex items-center justify-between border-b border-slate-800 pb-3">
                  <span className="text-base font-bold text-slate-100 font-mono">
                    {d.payrollYear}-{String(d.payrollMonth).padStart(2, '0')}
                  </span>
                  <span className="text-sm font-bold font-mono text-emerald-500">
                    Net: {d.netSalary}
                  </span>
                </div>
                <div className="grid grid-cols-2 gap-2 text-xs">
                  <div className="text-slate-400">Gross Salary: <strong className="text-slate-200 font-mono">{d.grossSalary}</strong></div>
                  <div className="text-slate-400">Total Deduction: <strong className="text-red-500 font-mono">{d.totalDeduction}</strong></div>
                  <div className="text-slate-400">Present Days: <strong className="text-slate-200">{d.presentDays} / {d.workingDays}</strong></div>
                  <div className="text-slate-400">Late / Half-Day: <strong className="text-slate-200">{d.lateCount} / {d.halfDays}</strong></div>
                  <div className="text-slate-400">Absent Days: <strong className="text-slate-200">{d.absentDays}</strong></div>
                  <div className="text-slate-400">Unpaid Leave: <strong className="text-slate-200">{d.unpaidLeaveDays}</strong></div>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
            Policy, Salary & Operations
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Correction approvals, payroll deductions, attendance policy rules, departments, and 5-second SLA metrics.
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
        {[
          { id: 'corrections', label: 'Corrections', icon: ClipboardCheck },
          { id: 'salary', label: 'Salary & Deductions', icon: DollarSign },
          { id: 'policies', label: 'Attendance Policies', icon: Sliders },
          { id: 'org', label: 'Departments & Roles', icon: Building2 },
          { id: 'performance', label: '5s Latency Telemetry', icon: Activity },
        ].map((tab) => {
          const Icon = tab.icon;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setActiveTab(tab.id)}
              className={`inline-flex items-center gap-2 px-4 py-2 rounded-lg text-sm font-medium cursor-pointer ${
                activeTab === tab.id
                  ? 'bg-blue-600 text-white'
                  : 'bg-slate-900 text-slate-300 border border-slate-800'
              }`}
            >
              <Icon size={15} />
              <span>{tab.label}</span>
            </button>
          );
        })}
      </div>

      {loading ? (
        <CardSkeleton count={3} />
      ) : (
        <>
          {/* CORRECTIONS TAB */}
          {activeTab === 'corrections' && (
            <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-3">
              <h2 className="text-base font-semibold text-slate-100">Attendance Correction Requests</h2>
              {corrections.length === 0 ? (
                <p className="text-xs text-slate-400">No correction requests found.</p>
              ) : (
                <div className="space-y-2.5">
                  {corrections.map((c) => (
                    <div key={c.id} className="p-4 rounded-lg bg-slate-950 border border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs">
                      <div className="min-w-0 flex-1">
                        <div className="font-semibold text-slate-100 break-words">
                          {c.staffName} ({c.staffCode}) • {c.sessionName}
                        </div>
                        <div className="text-slate-400 mt-0.5 break-words">
                          Requested: <strong>{c.previousStatus}</strong> → <strong className="text-blue-500">{c.requestedStatus}</strong>
                        </div>
                        <div className="text-slate-300 mt-1 break-words">{c.reason}</div>
                      </div>
                      <div className="flex flex-wrap items-center gap-2 shrink-0">
                        <StatusBadge status={c.approvalStatus} size="sm" />
                        {c.approvalStatus === 'PENDING' && (
                          <>
                            <button
                              type="button"
                              onClick={() => handleDecideCorrection(c.id, true)}
                              className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-emerald-600 hover:bg-emerald-500 text-white font-semibold cursor-pointer"
                            >
                              <Check size={13} /> Approve
                            </button>
                            <button
                              type="button"
                              onClick={() => handleDecideCorrection(c.id, false)}
                              className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-red-600 hover:bg-red-500 text-white font-semibold cursor-pointer"
                            >
                              <X size={13} /> Reject
                            </button>
                          </>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* SALARY & DEDUCTIONS TAB */}
          {activeTab === 'salary' && (
            <div className="space-y-6">
              <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 flex flex-wrap items-end justify-between gap-4 text-xs">
                <div className="flex flex-wrap items-end gap-3">
                  <div>
                    <label className="block text-slate-300 font-medium mb-1">Year</label>
                    <input
                      type="number"
                      value={periodYear}
                      onChange={(e) => setPeriodYear(Number(e.target.value))}
                      className="w-24 bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono"
                    />
                  </div>
                  <div>
                    <label className="block text-slate-300 font-medium mb-1">Month</label>
                    <input
                      type="number"
                      min={1}
                      max={12}
                      value={periodMonth}
                      onChange={(e) => setPeriodMonth(Number(e.target.value))}
                      className="w-20 bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono"
                    />
                  </div>
                  <button
                    type="button"
                    disabled={calculating}
                    onClick={handleCalculateMonthly}
                    className="inline-flex items-center gap-2 px-4 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-lg font-semibold cursor-pointer"
                  >
                    <Calculator size={14} />
                    <span>{calculating ? 'Calculating...' : 'Calculate Monthly Deductions'}</span>
                  </button>
                </div>

                {isAdmin && (
                  <form onSubmit={handleSaveSalaryStructure} className="w-full lg:w-auto grid grid-cols-1 sm:flex sm:flex-wrap items-end gap-2">
                    <div className="w-full sm:w-auto">
                      <label className="block text-slate-300 font-medium mb-1">Staff</label>
                      <select
                        required
                        value={editingSalary.staffId}
                        onChange={(e) => setEditingSalary({ ...editingSalary, staffId: e.target.value })}
                        className="w-full sm:w-auto bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                      >
                        <option value="">Select Staff...</option>
                        {structures.map((s) => (
                          <option key={s.staffProfileId} value={s.staffProfileId}>
                            {s.staffCode} - {s.staffName}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">Basic Salary</label>
                      <input
                        type="number"
                        required
                        min={1}
                        value={editingSalary.monthlyBasicSalary}
                        onChange={(e) => setEditingSalary({ ...editingSalary, monthlyBasicSalary: e.target.value })}
                        className="w-full sm:w-28 bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono"
                      />
                    </div>
                    <div>
                      <label className="block text-slate-300 font-medium mb-1">Allowances</label>
                      <input
                        type="number"
                        min={0}
                        value={editingSalary.allowances}
                        onChange={(e) => setEditingSalary({ ...editingSalary, allowances: e.target.value })}
                        className="w-full sm:w-24 bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono"
                      />
                    </div>
                    <button
                      type="submit"
                      className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg font-semibold cursor-pointer"
                    >
                      Save Salary
                    </button>
                  </form>
                )}
              </div>

              <div className="bg-slate-900 border border-slate-800 rounded-xl overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-950 text-slate-400 uppercase border-b border-slate-800">
                    <tr>
                      <th className="py-3 px-4">Staff</th>
                      <th className="py-3 px-4">Present / Work Days</th>
                      <th className="py-3 px-4">Lates / Half / Absent</th>
                      <th className="py-3 px-4">Gross</th>
                      <th className="py-3 px-4">Deduction</th>
                      <th className="py-3 px-4">Net Payable</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800">
                    {deductions.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="py-6 text-center text-slate-400">
                          Click &quot;Calculate Monthly Deductions&quot; to generate records for {periodYear}-{String(periodMonth).padStart(2, '0')}.
                        </td>
                      </tr>
                    ) : (
                      deductions.map((d) => (
                        <tr key={d.id}>
                          <td className="py-3 px-4 font-semibold text-slate-100">
                            {d.staffName} <span className="font-mono text-blue-500">({d.staffCode})</span>
                          </td>
                          <td className="py-3 px-4 font-mono text-slate-300">
                            {d.presentDays} / {d.workingDays}
                          </td>
                          <td className="py-3 px-4 font-mono text-slate-300">
                            {d.lateCount}L / {d.halfDays}H / {d.absentDays}A
                          </td>
                          <td className="py-3 px-4 font-mono text-slate-200">{d.grossSalary}</td>
                          <td className="py-3 px-4 font-mono text-red-500">{d.totalDeduction}</td>
                          <td className="py-3 px-4 font-mono font-bold text-emerald-500">{d.netSalary}</td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* POLICIES TAB */}
          {activeTab === 'policies' && policy && (
            <form onSubmit={handleSavePolicy} className="bg-slate-900 border border-slate-800 rounded-xl p-6 space-y-4 text-xs">
              <h2 className="text-base font-semibold text-slate-100 border-b border-slate-800 pb-3">
                Institutional Policy Configuration ({policy.policyName})
              </h2>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                {[
                  { key: 'graceMinutes', label: 'Late Grace Minutes', type: 'number' },
                  { key: 'earlyLeaveGraceMinutes', label: 'Early Leave Grace Minutes', type: 'number' },
                  { key: 'halfDayThresholdMinutes', label: 'Half-Day Max Minutes', type: 'number' },
                  { key: 'fullDayMinMinutes', label: 'Full-Day Min Minutes', type: 'number' },
                  { key: 'workingDaysPerMonth', label: 'Working Days / Month', type: 'number' },
                  { key: 'lateGraceCountPerMonth', label: 'Free Late Marks / Month', type: 'number' },
                  { key: 'lateDeductionPerInstance', label: 'Late Deduction Amount', type: 'number', step: '0.01' },
                  { key: 'halfDayDeductionFactor', label: 'Half-Day Deduction Ratio', type: 'number', step: '0.05' },
                  { key: 'unpaidAbsentDeductionFactor', label: 'Absent Deduction Ratio', type: 'number', step: '0.05' },
                  { key: 'faceMatchThreshold', label: 'Face Match Threshold', type: 'number', step: '0.01' },
                  { key: 'livenessMinScore', label: 'Liveness Min Score', type: 'number', step: '0.01' },
                ].map((field) => (
                  <div key={field.key}>
                    <label className="block text-slate-300 font-medium mb-1">{field.label}</label>
                    <input
                      type={field.type}
                      step={field.step}
                      disabled={!isAdmin}
                      value={policy[field.key] ?? ''}
                      onChange={(e) => setPolicy({ ...policy, [field.key]: Number(e.target.value) })}
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono disabled:opacity-60"
                    />
                  </div>
                ))}
              </div>
              {isAdmin && (
                <div className="flex justify-end pt-2">
                  <button
                    type="submit"
                    disabled={savingPolicy}
                    className="px-5 py-2.5 bg-blue-600 hover:bg-blue-500 text-white rounded-lg font-semibold cursor-pointer"
                  >
                    {savingPolicy ? 'Saving...' : 'Save Institutional Policy'}
                  </button>
                </div>
              )}
            </form>
          )}

          {/* DEPARTMENTS & DESIGNATIONS TAB */}
          {activeTab === 'org' && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 text-xs">
              <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4">
                <h2 className="text-base font-semibold text-slate-100">Departments ({departments.length})</h2>
                {isAdmin && (
                  <form onSubmit={handleAddDepartment} className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                    <input
                      type="text"
                      required
                      placeholder="Code (e.g. MECH)"
                      value={deptForm.code}
                      onChange={(e) => setDeptForm({ ...deptForm, code: e.target.value.toUpperCase() })}
                      className="bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono"
                    />
                    <input
                      type="text"
                      required
                      placeholder="Department Name"
                      value={deptForm.name}
                      onChange={(e) => setDeptForm({ ...deptForm, name: e.target.value })}
                      className="bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                    <button
                      type="submit"
                      className="inline-flex items-center justify-center gap-1 px-3 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-lg font-semibold cursor-pointer"
                    >
                      <Plus size={13} /> Add Department
                    </button>
                  </form>
                )}
                <div className="space-y-2">
                  {departments.map((d) => (
                    <div key={d.id} className="p-3 rounded-lg bg-slate-950 border border-slate-800 flex flex-wrap items-center justify-between gap-2">
                      <div className="min-w-0 flex-1 break-words">
                        <span className="font-mono text-blue-500 font-semibold mr-2">{d.code}</span>
                        <span className="text-slate-100 font-medium">{d.name}</span>
                      </div>
                      <div className="shrink-0">
                        <StatusBadge status={d.active ? 'ACTIVE' : 'CLOSED'} size="sm" />
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              <div className="bg-slate-900 border border-slate-800 rounded-xl p-5 space-y-4">
                <h2 className="text-base font-semibold text-slate-100">Designations ({designations.length})</h2>
                {isAdmin && (
                  <form onSubmit={handleAddDesignation} className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                    <input
                      type="text"
                      required
                      placeholder="Code (e.g. HOD)"
                      value={desigForm.code}
                      onChange={(e) => setDesigForm({ ...desigForm, code: e.target.value.toUpperCase() })}
                      className="bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100 font-mono"
                    />
                    <input
                      type="text"
                      required
                      placeholder="Designation Name"
                      value={desigForm.name}
                      onChange={(e) => setDesigForm({ ...desigForm, name: e.target.value })}
                      className="bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-slate-100"
                    />
                    <button
                      type="submit"
                      className="inline-flex items-center justify-center gap-1 px-3 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg font-semibold cursor-pointer"
                    >
                      <Plus size={13} /> Add Designation
                    </button>
                  </form>
                )}
                <div className="space-y-2">
                  {designations.map((g) => (
                    <div key={g.id} className="p-3 rounded-lg bg-slate-950 border border-slate-800 flex flex-wrap items-center justify-between gap-2">
                      <div className="min-w-0 flex-1 break-words">
                        <span className="font-mono text-indigo-500 font-semibold mr-2">{g.code}</span>
                        <span className="text-slate-100 font-medium">{g.name}</span>
                      </div>
                      <div className="shrink-0">
                        <StatusBadge status={g.active ? 'ACTIVE' : 'CLOSED'} size="sm" />
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}

          {/* PERFORMANCE TELEMETRY TAB */}
          {activeTab === 'performance' && (
            <div className="space-y-4 text-xs">
              {!perfData || !perfData.recent?.length ? (
                <div className="bg-slate-900 border border-slate-800 rounded-xl p-6 text-center text-slate-400">
                  No verification timing telemetry recorded yet. Run a face verification attempt to measure stage latencies.
                </div>
              ) : (
                <>
                  <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
                    {[
                      { label: 'Avg Total SLA', val: `${perfData.avgTotalMs} ms`, highlight: perfData.avgTotalMs <= 5000 },
                      { label: 'Avg Face Detect', val: `${perfData.avgFaceDetectionMs} ms` },
                      { label: 'Avg Liveness', val: `${perfData.avgLivenessMs} ms` },
                      { label: 'Avg Embedding', val: `${perfData.avgEmbeddingMs} ms` },
                      { label: 'Avg Matching', val: `${perfData.avgMatchingMs} ms` },
                    ].map((kpi) => (
                      <div key={kpi.label} className="bg-slate-900 border border-slate-800 rounded-xl p-4">
                        <span className="text-slate-400 block">{kpi.label}</span>
                        <span className={`font-mono text-lg font-bold mt-1 block ${kpi.highlight ? 'text-emerald-500' : 'text-slate-100'}`}>
                          {kpi.val}
                        </span>
                      </div>
                    ))}
                  </div>

                  <div className="bg-slate-900 border border-slate-800 rounded-xl overflow-x-auto">
                    <table className="w-full text-left">
                      <thead className="bg-slate-950 text-slate-400 uppercase border-b border-slate-800">
                        <tr>
                          <th className="py-2.5 px-3">Staff</th>
                          <th className="py-2.5 px-3">Type / Outcome</th>
                          <th className="py-2.5 px-3">Capture</th>
                          <th className="py-2.5 px-3">Detect</th>
                          <th className="py-2.5 px-3">Liveness</th>
                          <th className="py-2.5 px-3">Embed</th>
                          <th className="py-2.5 px-3">Match</th>
                          <th className="py-2.5 px-3">Total</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-800 font-mono">
                        {perfData.recent.map((r) => (
                          <tr key={r.id}>
                            <td className="py-2.5 px-3 text-blue-500">{r.staffCode || '—'}</td>
                            <td className="py-2.5 px-3 font-sans text-slate-200">{r.requestType} • {r.outcome}</td>
                            <td className="py-2.5 px-3 text-slate-400">{r.cameraCaptureMs ?? '—'}ms</td>
                            <td className="py-2.5 px-3 text-slate-400">{r.faceDetectionMs ?? '—'}ms</td>
                            <td className="py-2.5 px-3 text-slate-400">{r.livenessMs ?? '—'}ms</td>
                            <td className="py-2.5 px-3 text-slate-400">{r.embeddingMs ?? '—'}ms</td>
                            <td className="py-2.5 px-3 text-slate-400">{r.matchingMs ?? '—'}ms</td>
                            <td className={`py-2.5 px-3 font-bold ${r.totalMs <= 5000 ? 'text-emerald-500' : 'text-amber-500'}`}>
                              {r.totalMs}ms
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </>
              )}
            </div>
          )}
        </>
      )}
    </div>
  );
};
