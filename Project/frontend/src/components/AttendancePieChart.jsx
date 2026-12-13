import React, { useState } from 'react';
import { PieChart, Users, CheckCircle2, XCircle } from 'lucide-react';

export const AttendancePieChart = ({ 
  presentCount = 0, 
  absentCount = 0, 
  title = "Today's Attendance Overview",
  subtitle = "Present vs Absent Students & Staff",
  entityName = "Members"
}) => {
  const [hoveredSlice, setHoveredSlice] = useState(null);

  const total = presentCount + absentCount;
  const presentPct = total > 0 ? Math.round((presentCount / total) * 1000) / 10 : 0;
  const absentPct = total > 0 ? Math.round((absentCount / total) * 1000) / 10 : 0;

  // SVG Donut calculation
  const size = 200;
  const strokeWidth = 28;
  const radius = (size - strokeWidth) / 2;
  const center = size / 2;
  const circumference = 2 * Math.PI * radius;

  // Calculate stroke dash arrays
  const presentDash = (presentPct / 100) * circumference;
  const absentDash = (absentPct / 100) * circumference;
  const presentOffset = circumference * 0.25; // Rotate to start from top
  const absentOffset = presentOffset - presentDash;

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs flex flex-col justify-between">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-800">
        <div>
          <div className="flex items-center gap-2">
            <PieChart size={16} className="text-blue-500" />
            <h3 className="text-sm font-semibold text-slate-100">{title}</h3>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">{subtitle}</p>
        </div>
        <span className="text-xs font-mono font-medium px-2 py-0.5 rounded-sm bg-slate-800 text-slate-300 border border-slate-700">
          Total: {total}
        </span>
      </div>

      {/* Main Chart Section */}
      <div className="py-4 flex flex-col sm:flex-row items-center justify-center gap-6">
        {/* SVG Donut Circle */}
        <div className="relative flex items-center justify-center shrink-0">
          <svg viewBox={`0 0 ${size} ${size}`} className="w-40 h-40 sm:w-[200px] sm:h-[200px] max-w-full transform -rotate-90">
            <defs>
              <linearGradient id="presentGradient" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stopColor="#10b981" />
                <stop offset="100%" stopColor="#059669" />
              </linearGradient>
              <linearGradient id="absentGradient" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stopColor="#f43f5e" />
                <stop offset="100%" stopColor="#e11d48" />
              </linearGradient>
            </defs>

            {/* Background Empty Ring */}
            <circle
              cx={center}
              cy={center}
              r={radius}
              fill="transparent"
              stroke="currentColor"
              className="text-slate-200 dark:text-slate-800"
              strokeWidth={strokeWidth}
            />

            {total > 0 ? (
              <>
                {/* Present Slice */}
                {presentCount > 0 && (
                  <circle
                    cx={center}
                    cy={center}
                    r={radius}
                    fill="transparent"
                    stroke="url(#presentGradient)"
                    strokeWidth={hoveredSlice === 'present' ? strokeWidth + 4 : strokeWidth}
                    strokeDasharray={`${presentDash} ${circumference - presentDash}`}
                    strokeDashoffset={presentOffset}
                    strokeLinecap="round"
                    className="transition-all duration-300 cursor-pointer"
                    onMouseEnter={() => setHoveredSlice('present')}
                    onMouseLeave={() => setHoveredSlice(null)}
                  />
                )}

                {/* Absent Slice */}
                {absentCount > 0 && (
                  <circle
                    cx={center}
                    cy={center}
                    r={radius}
                    fill="transparent"
                    stroke="url(#absentGradient)"
                    strokeWidth={hoveredSlice === 'absent' ? strokeWidth + 4 : strokeWidth}
                    strokeDasharray={`${absentDash} ${circumference - absentDash}`}
                    strokeDashoffset={absentOffset}
                    strokeLinecap="round"
                    className="transition-all duration-300 cursor-pointer"
                    onMouseEnter={() => setHoveredSlice('absent')}
                    onMouseLeave={() => setHoveredSlice(null)}
                  />
                )}
              </>
            ) : null}
          </svg>

          {/* Center Callout */}
          <div className="absolute inset-0 flex flex-col items-center justify-center text-center pointer-events-none">
            {hoveredSlice === 'present' ? (
              <>
                <span className="text-xl font-bold font-mono text-emerald-400">{presentCount}</span>
                <span className="text-[11px] font-medium text-emerald-500 uppercase tracking-wider">{presentPct}% Present</span>
              </>
            ) : hoveredSlice === 'absent' ? (
              <>
                <span className="text-xl font-bold font-mono text-rose-400">{absentCount}</span>
                <span className="text-[11px] font-medium text-rose-500 uppercase tracking-wider">{absentPct}% Absent</span>
              </>
            ) : (
              <>
                <span className="text-2xl font-bold font-mono text-slate-100">
                  {total > 0 ? `${presentPct}%` : '—'}
                </span>
                <span className="text-[11px] text-slate-400 font-medium">Turnout</span>
              </>
            )}
          </div>
        </div>

        {/* Legend Cards */}
        <div className="flex-1 w-full space-y-2.5 max-w-xs">
          {/* Present Card */}
          <div 
            className={`p-3 rounded-lg border transition-all cursor-pointer ${
              hoveredSlice === 'present' 
                ? 'bg-emerald-50 dark:bg-emerald-950/40 border-emerald-500/50 shadow-sm' 
                : 'bg-slate-950/60 border-slate-800 hover:border-slate-700'
            }`}
            onMouseEnter={() => setHoveredSlice('present')}
            onMouseLeave={() => setHoveredSlice(null)}
          >
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <span className="w-2.5 h-2.5 rounded-full bg-emerald-500" />
                <span className="text-xs font-semibold text-slate-200">Present</span>
              </div>
              <span className="font-mono text-xs font-bold text-emerald-400">
                {presentCount} ({presentPct}%)
              </span>
            </div>
            <p className="text-[10px] text-slate-400 mt-1 pl-4.5">
              Verified & marked attendance
            </p>
          </div>

          {/* Absent Card */}
          <div 
            className={`p-3 rounded-lg border transition-all cursor-pointer ${
              hoveredSlice === 'absent' 
                ? 'bg-rose-50 dark:bg-rose-950/40 border-rose-500/50 shadow-sm' 
                : 'bg-slate-950/60 border-slate-800 hover:border-slate-700'
            }`}
            onMouseEnter={() => setHoveredSlice('absent')}
            onMouseLeave={() => setHoveredSlice(null)}
          >
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <span className="w-2.5 h-2.5 rounded-full bg-rose-500" />
                <span className="text-xs font-semibold text-slate-200">Absent</span>
              </div>
              <span className="font-mono text-xs font-bold text-rose-400">
                {absentCount} ({absentPct}%)
              </span>
            </div>
            <p className="text-[10px] text-slate-400 mt-1 pl-4.5">
              Default absent / pending check-in
            </p>
          </div>
        </div>
      </div>

      {/* Footer Info */}
      <div className="pt-3 border-t border-slate-800/80 flex items-center justify-between text-[11px] text-slate-400">
        <span>Roster Base: {entityName}</span>
        <span className="font-mono text-slate-300">
          Ratio: {presentCount}P / {absentCount}A
        </span>
      </div>
    </div>
  );
};
