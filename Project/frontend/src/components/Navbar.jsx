import React, { useState, useEffect } from 'react';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { StatusBadge } from './StatusBadge';
import { 
  ShieldCheck, 
  MapPin, 
  Users, 
  Calendar, 
  CalendarDays,
  DollarSign,
  FileText, 
  LayoutDashboard, 
  User as UserIcon, 
  LogOut,
  Menu,
  X,
  ChevronRight,
  Activity,
  ScanFace,
  Sun,
  Moon
} from 'lucide-react';

export const Navbar = ({ activeTab, setActiveTab }) => {
  const { user, logout, isAdmin, isTeacher, isStaff, canManageSessions, canManageStaff } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const [mobileDrawerOpen, setMobileDrawerOpen] = useState(false);

  // Close drawer on Escape key
  useEffect(() => {
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && mobileDrawerOpen) {
        setMobileDrawerOpen(false);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [mobileDrawerOpen]);

  // Lock body scroll when mobile drawer is open
  useEffect(() => {
    if (mobileDrawerOpen) {
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = '';
    }
    return () => {
      document.body.style.overflow = '';
    };
  }, [mobileDrawerOpen]);

  const navItems = [
    {
      id: 'attendance',
      label: 'Mark Attendance',
      icon: MapPin,
      visible: true,
      badge: 'Live',
    },
    {
      id: 'dashboard',
      label: 'Dashboard',
      icon: LayoutDashboard,
      visible: true,
    },
    {
      id: 'sessions',
      label: 'Sessions',
      icon: Calendar,
      visible: canManageSessions,
    },
    {
      id: 'staff',
      label: 'Staff Directory',
      icon: Users,
      visible: canManageStaff,
    },
    {
      id: 'reports',
      label: isStaff ? 'My Attendance' : 'Reports & Logs',
      icon: FileText,
      visible: true,
    },
    {
      id: 'leaves',
      label: 'Leaves & Holidays',
      icon: CalendarDays,
      visible: true,
    },
    {
      id: 'operations',
      label: canManageSessions ? 'Policy & Salary' : 'My Salary',
      icon: DollarSign,
      visible: true,
    },
    {
      id: 'profile',
      label: 'My Profile',
      icon: UserIcon,
      visible: true,
    },
  ];

  const handleTabClick = (tabId) => {
    setActiveTab(tabId);
    setMobileDrawerOpen(false);
  };

  const getRole = () => {
    if (isAdmin) return 'ADMIN';
    if (isTeacher) return 'TEACHER';
    return 'STAFF';
  };

  const activeItem = navItems.find((item) => item.id === activeTab);

  return (
    <>
      {/* =========================================================================
          DESKTOP SIDEBAR (Static on desktop: md:flex)
          ========================================================================= */}
      <aside 
        className="hidden md:flex md:w-64 md:flex-col md:fixed md:inset-y-0 bg-slate-900 border-r border-slate-800 z-30 select-none"
        aria-label="Desktop Sidebar"
      >
        {/* Brand Header */}
        <div className="h-16 flex items-center px-4 border-b border-slate-800 gap-2.5">
          <div className="w-9 h-9 rounded-lg bg-slate-950 border border-slate-800 p-1 flex items-center justify-center shrink-0 shadow-xs">
            <img src="/logo-icon.png" alt="BioFence Logo" className="w-full h-full object-contain" />
          </div>
          <div className="min-w-0">
            <img src="/biofence-wordmark.png" alt="BioFence" className="h-6 w-auto object-contain" />
            <div className="text-[10px] text-slate-400 font-normal truncate">
              Biometric & Geofencing
            </div>
          </div>
        </div>

        {/* Navigation Section */}
        <div className="flex-1 flex flex-col justify-between overflow-y-auto px-3 py-4">
          <nav className="space-y-1" aria-label="Main Navigation">
            <div className="px-3 pb-2 text-[11px] font-semibold tracking-wider text-slate-400 uppercase">
              Operations
            </div>

            {navItems
              .filter((item) => item.visible)
              .map((item) => {
                const Icon = item.icon;
                const isActive = activeTab === item.id;
                return (
                  <button
                    key={item.id}
                    onClick={() => handleTabClick(item.id)}
                    className={`w-full flex items-center justify-between px-3 py-2 text-sm font-medium rounded-md transition-colors ${
                      isActive
                        ? 'bg-blue-600/10 text-blue-400 border border-blue-500/20'
                        : 'text-slate-300 hover:bg-slate-800/80 hover:text-slate-100 border border-transparent'
                    }`}
                  >
                    <div className="flex items-center gap-3">
                      <Icon
                        size={17}
                        className={isActive ? 'text-blue-400' : 'text-slate-400'}
                        strokeWidth={isActive ? 2.2 : 1.8}
                      />
                      <span>{item.label}</span>
                    </div>

                    {item.badge && (
                      <span className="text-[10px] font-semibold uppercase px-1.5 py-0.5 rounded-sm bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                        {item.badge}
                      </span>
                    )}
                  </button>
                );
              })}
          </nav>

          {/* System Status Indicator */}
          <div className="mt-6 pt-4 border-t border-slate-800/80 px-3">
            <div className="flex items-center justify-between text-xs text-slate-400 bg-slate-950/60 p-2.5 rounded-md border border-slate-800">
              <div className="flex items-center gap-2">
                <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
                <span className="font-mono text-[11px] text-slate-300">Biometric Engine</span>
              </div>
              <span className="text-[10px] font-medium text-emerald-400">Online</span>
            </div>
          </div>
        </div>

        {/* User Profile Snippet in Sidebar */}
        <div className="p-3 border-t border-slate-800 bg-slate-900/60">
          <div className="flex items-center justify-between p-2 rounded-md hover:bg-slate-800/60 transition-colors">
            <div className="flex items-center gap-2.5 min-w-0">
              <div className="w-8 h-8 rounded-full bg-slate-800 border border-slate-700 flex items-center justify-center text-xs font-semibold text-slate-200 shrink-0">
                {(user?.fullName || user?.username || 'U').charAt(0).toUpperCase()}
              </div>
              <div className="min-w-0 text-left">
                <p className="text-xs font-medium text-slate-200 truncate">
                  {user?.fullName || user?.username}
                </p>
                <div className="flex items-center gap-1.5 mt-0.5">
                  <StatusBadge status={getRole()} size="sm" />
                </div>
              </div>
            </div>

            <div className="flex items-center gap-1">
              <button
                type="button"
                onClick={toggleTheme}
                className="p-1.5 text-slate-400 hover:text-slate-100 hover:bg-slate-800 rounded transition-colors"
                title={theme === 'dark' ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
                aria-label="Toggle theme"
              >
                {theme === 'dark' ? <Sun size={15} className="text-amber-400" /> : <Moon size={15} className="text-blue-500" />}
              </button>
              <button
                onClick={logout}
                className="p-1.5 text-slate-400 hover:text-red-400 hover:bg-slate-800 rounded transition-colors"
                title="Sign out of account"
                aria-label="Sign out"
              >
                <LogOut size={16} />
              </button>
            </div>
          </div>
        </div>
      </aside>

      {/* =========================================================================
          TOP NAVBAR (Visible on all devices, adjusted for desktop sidebar)
          ========================================================================= */}
      <header className="sticky top-0 z-20 md:pl-64 bg-slate-900/95 backdrop-blur-xs border-b border-slate-800">
        <div className="flex items-center justify-between h-16 px-4 sm:px-6">
          {/* Left: Mobile Toggle & Page Breadcrumb */}
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileDrawerOpen(true)}
              className="md:hidden p-2 rounded-md text-slate-400 hover:text-slate-100 hover:bg-slate-800 transition-colors"
              aria-label="Open navigation menu"
              aria-expanded={mobileDrawerOpen}
            >
              <Menu size={20} />
            </button>

            {/* Breadcrumb / Title */}
            <div className="flex items-center gap-2 text-sm min-w-0">
              <span className="hidden sm:inline text-slate-400 font-normal shrink-0">BioFence</span>
              <ChevronRight size={14} className="hidden sm:inline text-slate-600 shrink-0" />
              <span className="font-semibold text-slate-100 truncate">
                {activeItem?.label || 'Portal'}
              </span>
            </div>
          </div>

          {/* Right: Quick User Info & Actions */}
          <div className="flex items-center gap-1.5 sm:gap-2.5 shrink-0">
            {/* Theme Toggle Button */}
            <button
              type="button"
              onClick={toggleTheme}
              className="flex items-center gap-1.5 px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:text-slate-100 hover:bg-slate-800 rounded-md border border-slate-800 transition-colors cursor-pointer"
              title={theme === 'dark' ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
              aria-label="Toggle theme mode"
            >
              {theme === 'dark' ? (
                <>
                  <Sun size={15} className="text-amber-400" />
                  <span className="hidden sm:inline">Light</span>
                </>
              ) : (
                <>
                  <Moon size={15} className="text-blue-500" />
                  <span className="hidden sm:inline">Dark</span>
                </>
              )}
            </button>

            <div className="hidden sm:flex items-center gap-2 text-xs text-slate-400">
              <span className="font-mono text-slate-400 bg-slate-800 px-2 py-0.5 rounded border border-slate-700">
                {user?.staffCode || 'STAFF-AUTH'}
              </span>
            </div>

            <button
              onClick={logout}
              className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-red-400 hover:bg-slate-800 rounded-md border border-slate-800 transition-colors"
            >
              <LogOut size={14} />
              <span className="hidden sm:inline">Sign Out</span>
            </button>
          </div>
        </div>
      </header>

      {/* =========================================================================
          MOBILE DRAWER / SLIDE-OVER (Mobile First: 320px, 375px, etc.)
          ========================================================================= */}
      {mobileDrawerOpen && (
        <div className="md:hidden fixed inset-0 z-50 flex" role="dialog" aria-modal="true">
          {/* Backdrop */}
          <div 
            className="fixed inset-0 bg-slate-950/80 backdrop-blur-xs transition-opacity"
            onClick={() => setMobileDrawerOpen(false)}
            aria-hidden="true"
          />

          {/* Drawer Content */}
          <div className="relative flex-1 flex flex-col max-w-xs w-full bg-slate-900 border-r border-slate-800">
            {/* Drawer Header */}
            <div className="h-16 flex items-center justify-between px-4 border-b border-slate-800">
              <div className="flex items-center gap-2">
                <div className="w-8 h-8 rounded-md bg-slate-950 border border-slate-800 p-1 flex items-center justify-center">
                  <img src="/logo-icon.png" alt="BioFence Logo" className="w-full h-full object-contain" />
                </div>
                <img src="/biofence-wordmark.png" alt="BioFence" className="h-5 w-auto object-contain" />
              </div>
              <button
                type="button"
                onClick={() => setMobileDrawerOpen(false)}
                className="p-1.5 rounded-md text-slate-400 hover:text-slate-100 hover:bg-slate-800 transition-colors"
                aria-label="Close navigation menu"
              >
                <X size={18} />
              </button>
            </div>

            {/* Drawer Navigation List */}
            <div className="flex-1 overflow-y-auto px-4 py-4 space-y-1">
              <div className="px-3 pb-2 text-[11px] font-semibold tracking-wider text-slate-400 uppercase">
                Menu
              </div>

              {navItems
                .filter((item) => item.visible)
                .map((item) => {
                  const Icon = item.icon;
                  const isActive = activeTab === item.id;
                  return (
                    <button
                      key={item.id}
                      onClick={() => handleTabClick(item.id)}
                      className={`w-full flex items-center justify-between px-3 py-2.5 text-sm font-medium rounded-md transition-colors ${
                        isActive
                          ? 'bg-blue-600/10 text-blue-400 border border-blue-500/20'
                          : 'text-slate-300 hover:bg-slate-800 hover:text-slate-100 border border-transparent'
                      }`}
                    >
                      <div className="flex items-center gap-3">
                        <Icon size={18} className={isActive ? 'text-blue-400' : 'text-slate-400'} />
                        <span>{item.label}</span>
                      </div>
                      {item.badge && (
                        <span className="text-[10px] font-semibold uppercase px-1.5 py-0.5 rounded-sm bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                          {item.badge}
                        </span>
                      )}
                    </button>
                  );
                })}
            </div>

            {/* Mobile Drawer Footer User Profile */}
            <div className="p-4 border-t border-slate-800 bg-slate-900/90">
              <div className="flex items-center justify-between gap-2 mb-3">
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold text-slate-200 truncate">
                    {user?.fullName || user?.username}
                  </div>
                  <div className="text-[11px] text-slate-400 font-mono truncate">
                    {user?.staffCode || user?.email}
                  </div>
                </div>
                <div className="shrink-0">
                  <StatusBadge status={getRole()} size="sm" />
                </div>
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={toggleTheme}
                  className="flex-1 flex items-center justify-center gap-1.5 px-3 py-2 text-xs font-medium text-slate-300 hover:bg-slate-800 rounded-md border border-slate-800 transition-colors"
                >
                  {theme === 'dark' ? (
                    <>
                      <Sun size={14} className="text-amber-400" />
                      <span>Light</span>
                    </>
                  ) : (
                    <>
                      <Moon size={14} className="text-blue-500" />
                      <span>Dark</span>
                    </>
                  )}
                </button>
                <button
                  onClick={logout}
                  className="flex-1 flex items-center justify-center gap-1.5 px-3 py-2 text-xs font-medium text-red-400 hover:bg-red-500/10 rounded-md border border-red-500/20 transition-colors"
                >
                  <LogOut size={14} />
                  <span>Sign Out</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
