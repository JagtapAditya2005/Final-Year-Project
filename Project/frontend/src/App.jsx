import React, { useState } from 'react';
import { ThemeProvider } from './context/ThemeContext';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { LoginPage } from './pages/LoginPage';
import { FirstLoginVerificationPage } from './pages/FirstLoginVerificationPage';
import { Navbar } from './components/Navbar';
import { AttendanceMarkingPage } from './pages/AttendanceMarkingPage';
import { SessionManagementPage } from './pages/SessionManagementPage';
import { StaffManagementPage } from './pages/StaffManagementPage';
import { ReportsPage } from './pages/ReportsPage';
import { DashboardPage } from './pages/DashboardPage';
import { ProfilePage } from './pages/ProfilePage';
import { LeaveHolidayPage } from './pages/LeaveHolidayPage';
import { AdminOperationsPage } from './pages/AdminOperationsPage';
import { ShieldCheck, Loader2 } from 'lucide-react';

const AppContent = () => {
  const { user, loading, canManageSessions, canManageStaff } = useAuth();
  const [activeTab, setActiveTab] = useState('attendance');

  if (loading) {
    return (
      <div className="min-h-screen bg-slate-950 flex flex-col items-center justify-center p-4">
        <div className="flex flex-col items-center gap-3">
          <div className="w-10 h-10 rounded-lg bg-blue-600/10 border border-blue-500/20 flex items-center justify-center text-blue-500">
            <Loader2 size={20} className="animate-spin" />
          </div>
          <div className="text-center">
            <p className="text-sm font-medium text-slate-200">Authenticating Credentials</p>
            <p className="text-xs text-slate-500 mt-0.5">Connecting to Biometric & Geo services...</p>
          </div>
        </div>
      </div>
    );
  }

  if (!user) {
    return <LoginPage />;
  }

  if (user.role === 'ROLE_STAFF' && (!user.mobileVerified || user.mustChangePassword)) {
    return <FirstLoginVerificationPage />;
  }

  const renderActivePage = () => {
    switch (activeTab) {
      case 'attendance':
        return <AttendanceMarkingPage />;
      case 'dashboard':
        return <DashboardPage />;
      case 'sessions':
        return canManageSessions ? <SessionManagementPage /> : <AttendanceMarkingPage />;
      case 'staff':
        return canManageStaff ? <StaffManagementPage /> : <AttendanceMarkingPage />;
      case 'reports':
        return <ReportsPage />;
      case 'leaves':
        return <LeaveHolidayPage />;
      case 'operations':
        return <AdminOperationsPage />;
      case 'profile':
        return <ProfilePage />;
      default:
        return <AttendanceMarkingPage />;
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 dark:bg-slate-950 dark:text-slate-100 flex flex-col antialiased">
      {/* Navigation (Sidebar on Desktop + Top Bar + Mobile Drawer) */}
      <Navbar activeTab={activeTab} setActiveTab={setActiveTab} />

      {/* Main Content Area (Offset for Desktop Sidebar) */}
      <main className="flex-1 md:pl-64 flex flex-col min-w-0">
        <div className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-6">
          {renderActivePage()}
        </div>

        {/* Global SaaS Minimal Footer */}
        <footer className="border-t border-slate-800/80 bg-slate-900/40 py-4 px-6 text-center text-xs text-slate-500">
          <div className="max-w-7xl mx-auto flex flex-col sm:flex-row items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <img src="/logo-icon.png" alt="BioFence" className="w-4 h-4 object-contain" />
              <span className="font-medium text-slate-300">BioFence Enterprise System</span>
              <span className="text-slate-600">•</span>
              <span>v2.4 Production</span>
            </div>
            <div className="text-[11px] text-slate-500">
              Spring Boot 3.3 • FaceNet VGGFace2 & MediaPipe • PostgreSQL
            </div>
          </div>
        </footer>
      </main>
    </div>
  );
};

export default function App() {
  return (
    <ThemeProvider>
      <AuthProvider>
        <ToastProvider>
          <AppContent />
        </ToastProvider>
      </AuthProvider>
    </ThemeProvider>
  );
}
