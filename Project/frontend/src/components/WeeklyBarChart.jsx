import React, { useState } from 'react';
import { BarChart3, TrendingUp, Calendar, CheckCircle2, XCircle } from 'lucide-react';

export const WeeklyBarChart = ({ 
  weeklyData = [], 
  title = "Weekly Report Analysis", 
  subtitle = "Last 7 days attendance trends & turnout" 
}) => {
  const [activeDayIndex, setActiveDayIndex] = useState(null);

  // If empty or loading, fallback sample data
  const data = weeklyData && weeklyData.length > 0 ? weeklyData : [
    { day: 'Mon', date: '2026-10-19', formattedDate: '19 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
    { day: 'Tue', date: '2026-10-20', formattedDate: '20 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
    { day: 'Wed', date: '2026-10-21', formattedDate: '21 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
    { day: 'Thu', date: '2026-10-22', formattedDate: '22 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
    { day: 'Fri', date: '2026-10-23', formattedDate: '23 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
    { day: 'Sat', date: '2026-10-24', formattedDate: '24 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
    { day: 'Sun', date: '2026-10-25', formattedDate: '25 Oct', presentCount: 0, absentCount: 0, turnoutRate: 0 },
  ];

  // Find max value for scaling
  const maxVal = Math.max(
    5,
    ...data.map((d) => Math.max(d.presentCount || 0, d.absentCount || 0))
  );

  // Totals for weekly summary
  const totalWeeklyPresent = data.reduce((acc, curr) => acc + (curr.presentCount || 0), 0);
  const totalWeeklyAbsent = data.reduce((acc, curr) => acc + (curr.absentCount || 0), 0);
  const totalWeeklyOverall = totalWeeklyPresent + totalWeeklyAbsent;
  const avgTurnoutRate = totalWeeklyOverall > 0 
    ? Math.round((totalWeeklyPresent / totalWeeklyOverall) * 1000) / 10 
    : 0;

  const activeItem = activeDayIndex !== null ? data[activeDayIndex] : null;

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-lg p-5 shadow-xs flex flex-col justify-between">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between pb-4 border-b border-slate-800 gap-2">
        <div>
          <div className="flex items-center gap-2">
            <BarChart3 size={16} className="text-blue-500" />
            <h3 className="text-sm font-semibold text-slate-100">{title}</h3>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">{subtitle}</p>
        </div>

        {/* Legend */}
        <div className="flex items-center gap-4 text-xs">
          <div className="flex items-center gap-1.5">
            <span className="w-2.5 h-2.5 rounded-sm bg-emerald-500" />
            <span className="text-slate-300 font-medium">Present</span>
          </div>
          <div className="flex items-center gap-1.5">
            <span className="w-2.5 h-2.5 rounded-sm bg-rose-500" />
            <span className="text-slate-300 font-medium">Absent</span>
          </div>
        </div>
      </div>

      {/* Bar Chart Area */}
      <div className="py-5">
        <div className="h-48 flex items-end justify-between gap-1 sm:gap-4 pt-6 px-0.5 sm:px-1 relative">
          {/* Subtle Horizontal Gridlines */}
          <div className="absolute inset-x-0 top-6 border-b border-slate-800/60 pointer-events-none" />
          <div className="absolute inset-x-0 top-1/2 border-b border-slate-800/40 pointer-events-none" />
          <div className="absolute inset-x-0 bottom-8 border-b border-slate-800 pointer-events-none" />

          {data.map((item, idx) => {
            const pHeight = maxVal > 0 ? ((item.presentCount || 0) / maxVal) * 100 : 0;
            const aHeight = maxVal > 0 ? ((item.absentCount || 0) / maxVal) * 100 : 0;
            const isHovered = activeDayIndex === idx;

            return (
              <div
                key={item.date || idx}
                className="flex-1 flex flex-col items-center h-full justify-end relative group cursor-pointer"
                onMouseEnter={() => setActiveDayIndex(idx)}
                onMouseLeave={() => setActiveDayIndex(null)}
              >
                {/* Floating Tooltip */}
                {isHovered && (
                  <div
                    className={`absolute -top-12 z-20 bg-slate-950 border border-slate-700 text-slate-100 text-[11px] rounded-md px-2.5 py-1.5 shadow-xl whitespace-nowrap pointer-events-none transition-all ${
                      idx <= 1
                        ? 'left-0'
                        : idx >= data.length - 2
                        ? 'right-0'
                        : 'left-1/2 -translate-x-1/2'
                    }`}
                  >
                    <p className="font-semibold text-slate-200">
                      {item.day}, {item.formattedDate || item.date}
                    </p>
                    <div className="flex items-center gap-2 mt-0.5">
                      <span className="text-emerald-400">Present: {item.presentCount || 0}</span>
                      <span className="text-slate-600">•</span>
                      <span className="text-rose-400">Absent: {item.absentCount || 0}</span>
                      {item.turnoutRate !== undefined && (
                        <>
                          <span className="text-slate-600">•</span>
                          <span className="text-amber-400 font-mono">{item.turnoutRate}%</span>
                        </>
                      )}
                    </div>
                  </div>
                )}

                {/* Bars Container */}
                <div className="w-full flex items-end justify-center gap-1 sm:gap-1.5 h-36">
                  {/* Present Bar */}
                  <div className="w-3 sm:w-5 bg-slate-950/60 rounded-t-sm h-full flex items-end">
                    <div
                      className={`w-full rounded-t-sm transition-all duration-300 ${
                        isHovered ? 'bg-emerald-400 shadow-sm shadow-emerald-500/20' : 'bg-emerald-500'
                      }`}
                      style={{ height: `${Math.max(4, pHeight)}%` }}
                    />
                  </div>

                  {/* Absent Bar */}
                  <div className="w-3 sm:w-5 bg-slate-950/60 rounded-t-sm h-full flex items-end">
                    <div
                      className={`w-full rounded-t-sm transition-all duration-300 ${
                        isHovered ? 'bg-rose-400 shadow-sm shadow-rose-500/20' : 'bg-rose-500/80'
                      }`}
                      style={{ height: `${Math.max(4, aHeight)}%` }}
                    />
                  </div>
                </div>

                {/* Day Label */}
                <div className="mt-2 text-center">
                  <span className={`text-[11px] font-medium transition-colors ${
                    isHovered ? 'text-blue-400 font-semibold' : 'text-slate-400'
                  }`}>
                    {item.day}
                  </span>
                  <p className="text-[9px] text-slate-400 font-mono hidden sm:block">
                    {item.formattedDate ? item.formattedDate.split(' ')[0] : ''}
                  </p>
                </div>
              </div>
            );
          })}
        </div>
      </div>

      {/* Footer Weekly Summary Stats */}
      <div className="pt-3 border-t border-slate-800/80 flex flex-wrap items-center justify-between gap-3 text-xs">
        <div className="flex items-center gap-1.5 text-slate-400">
          <Calendar size={13} className="text-slate-400" />
          <span>7-Day Turnout Avg:</span>
          <span className="font-mono font-semibold text-emerald-400">{avgTurnoutRate}%</span>
        </div>

        <div className="flex items-center gap-3">
          <span className="text-[11px] text-slate-400">
            Weekly Total: <strong className="text-slate-200">{totalWeeklyPresent}</strong> Present / <strong className="text-slate-200">{totalWeeklyAbsent}</strong> Absent
          </span>
        </div>
      </div>
    </div>
  );
};
