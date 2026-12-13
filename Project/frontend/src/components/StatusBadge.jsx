import React from 'react';

/**
 * StatusBadge - Handcrafted SaaS pill badge inspired by Stripe & Linear.
 * Uses slate neutral foundation with semantic color accents (no neon glows).
 */
export const StatusBadge = ({ status, size = 'md' }) => {
  const normalized = (status || '').toUpperCase();

  const sizeClasses = size === 'sm' 
    ? 'text-xs px-2 py-0.5' 
    : 'text-xs px-2.5 py-1 font-medium';

  // Return semantic styles
  switch (normalized) {
    case 'PRESENT':
    case 'ACTIVE':
    case 'ENROLLED':
    case 'APPROVED':
    case 'CHECKED_OUT':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" aria-hidden="true" />
          <span>{normalized === 'PRESENT' ? 'Present' : normalized === 'ACTIVE' ? 'Active' : normalized === 'APPROVED' ? 'Approved' : normalized === 'CHECKED_OUT' ? 'Checked Out' : 'Enrolled'}</span>
        </span>
      );

    case 'MANUALLY_VERIFIED':
    case 'ON_DUTY':
    case 'CHECKED_IN':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-sky-500/10 text-sky-600 dark:text-sky-400 border border-sky-500/20 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-sky-400" aria-hidden="true" />
          <span>{normalized === 'ON_DUTY' ? 'On Duty' : normalized === 'CHECKED_IN' ? 'Checked In' : 'Manual Verified'}</span>
        </span>
      );

    case 'EXCUSED':
    case 'SCHEDULED':
    case 'EXPIRED':
    case 'PENDING':
    case 'PENDING_REVIEW':
    case 'HALF_DAY':
    case 'LATE':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-amber-500/10 text-amber-600 dark:text-amber-400 border border-amber-500/20 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-amber-500" aria-hidden="true" />
          <span>{normalized === 'EXCUSED' ? 'Excused' : normalized === 'SCHEDULED' ? 'Scheduled' : normalized === 'PENDING' ? 'Pending' : normalized === 'HALF_DAY' ? 'Half Day' : normalized === 'LATE' ? 'Late' : normalized === 'PENDING_REVIEW' ? 'Pending Review' : 'Expired'}</span>
        </span>
      );

    case 'ABSENT':
    case 'CLOSED':
    case 'NOT_ENROLLED':
    case 'REJECTED':
    case 'REVOKED':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-red-500/10 text-red-600 dark:text-red-400 border border-red-500/20 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-red-500" aria-hidden="true" />
          <span>{normalized === 'ABSENT' ? 'Absent' : normalized === 'CLOSED' ? 'Closed' : normalized === 'REJECTED' ? 'Rejected' : normalized === 'REVOKED' ? 'Revoked' : 'Not Enrolled'}</span>
        </span>
      );

    case 'ADMIN':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-purple-500/10 text-purple-400 border border-purple-500/20 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-purple-400" aria-hidden="true" />
          <span>Administrator</span>
        </span>
      );

    case 'TEACHER':
    case 'FACULTY':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-blue-500/10 text-blue-400 border border-blue-500/20 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-blue-400" aria-hidden="true" />
          <span>Faculty</span>
        </span>
      );

    case 'STAFF':
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-slate-500/10 text-slate-300 border border-slate-700 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-slate-400" aria-hidden="true" />
          <span>Staff</span>
        </span>
      );

    default:
      return (
        <span className={`inline-flex items-center gap-1.5 rounded-full bg-slate-800 text-slate-300 border border-slate-700 ${sizeClasses}`}>
          <span className="w-1.5 h-1.5 rounded-full bg-slate-400" aria-hidden="true" />
          <span>{status || 'Unknown'}</span>
        </span>
      );
  }
};
