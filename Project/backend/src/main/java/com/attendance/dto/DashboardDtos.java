package com.attendance.dto;

import java.util.List;

public class DashboardDtos {

    public static class DashboardSummaryDto {
        private long totalStaff;
        private long enrolledStaff;
        private long activeSessionsCount;
        private long attendanceTodayCount;
        private double attendanceRatePercent;
        private long successfulVerifications;
        private long failedVerifications;
        private long presentTodayCount;
        private long absentTodayCount;
        private List<DepartmentStat> departmentStats;
        private List<WeeklyDayStat> weeklyStats;

        public DashboardSummaryDto() {}

        public long getTotalStaff() { return totalStaff; }
        public void setTotalStaff(long totalStaff) { this.totalStaff = totalStaff; }

        public long getEnrolledStaff() { return enrolledStaff; }
        public void setEnrolledStaff(long enrolledStaff) { this.enrolledStaff = enrolledStaff; }

        public long getActiveSessionsCount() { return activeSessionsCount; }
        public void setActiveSessionsCount(long activeSessionsCount) { this.activeSessionsCount = activeSessionsCount; }

        public long getAttendanceTodayCount() { return attendanceTodayCount; }
        public void setAttendanceTodayCount(long attendanceTodayCount) { this.attendanceTodayCount = attendanceTodayCount; }

        public long getPresentTodayCount() { return presentTodayCount; }
        public void setPresentTodayCount(long presentTodayCount) { this.presentTodayCount = presentTodayCount; }

        public long getAbsentTodayCount() { return absentTodayCount; }
        public void setAbsentTodayCount(long absentTodayCount) { this.absentTodayCount = absentTodayCount; }

        public double getAttendanceRatePercent() { return attendanceRatePercent; }
        public void setAttendanceRatePercent(double attendanceRatePercent) { this.attendanceRatePercent = attendanceRatePercent; }

        public long getSuccessfulVerifications() { return successfulVerifications; }
        public void setSuccessfulVerifications(long successfulVerifications) { this.successfulVerifications = successfulVerifications; }

        public long getFailedVerifications() { return failedVerifications; }
        public void setFailedVerifications(long failedVerifications) { this.failedVerifications = failedVerifications; }

        public List<DepartmentStat> getDepartmentStats() { return departmentStats; }
        public void setDepartmentStats(List<DepartmentStat> departmentStats) { this.departmentStats = departmentStats; }

        public List<WeeklyDayStat> getWeeklyStats() { return weeklyStats; }
        public void setWeeklyStats(List<WeeklyDayStat> weeklyStats) { this.weeklyStats = weeklyStats; }
    }

    public static class WeeklyDayStat {
        private String day;
        private String date;
        private String formattedDate;
        private long presentCount;
        private long absentCount;
        private double turnoutRate;

        public WeeklyDayStat() {}

        public WeeklyDayStat(String day, String date, String formattedDate, long presentCount, long absentCount, double turnoutRate) {
            this.day = day;
            this.date = date;
            this.formattedDate = formattedDate;
            this.presentCount = presentCount;
            this.absentCount = absentCount;
            this.turnoutRate = turnoutRate;
        }

        public String getDay() { return day; }
        public void setDay(String day) { this.day = day; }

        public String getDate() { return date; }
        public void setDate(String date) { this.date = date; }

        public String getFormattedDate() { return formattedDate; }
        public void setFormattedDate(String formattedDate) { this.formattedDate = formattedDate; }

        public long getPresentCount() { return presentCount; }
        public void setPresentCount(long presentCount) { this.presentCount = presentCount; }

        public long getAbsentCount() { return absentCount; }
        public void setAbsentCount(long absentCount) { this.absentCount = absentCount; }

        public double getTurnoutRate() { return turnoutRate; }
        public void setTurnoutRate(double turnoutRate) { this.turnoutRate = turnoutRate; }
    }

    public static class StaffDashboardSummaryDto {
        private String staffCode;
        private String fullName;
        private String department;
        private String designation;
        private boolean biometricEnrolled;
        private long totalSessions;
        private long presentCount;
        private long absentCount;
        private double attendancePercentage;
        private List<WeeklyDayStat> weeklyHistory;

        public StaffDashboardSummaryDto() {}

        public String getStaffCode() { return staffCode; }
        public void setStaffCode(String staffCode) { this.staffCode = staffCode; }

        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

        public String getDesignation() { return designation; }
        public void setDesignation(String designation) { this.designation = designation; }

        public boolean isBiometricEnrolled() { return biometricEnrolled; }
        public void setBiometricEnrolled(boolean biometricEnrolled) { this.biometricEnrolled = biometricEnrolled; }

        public long getTotalSessions() { return totalSessions; }
        public void setTotalSessions(long totalSessions) { this.totalSessions = totalSessions; }

        public long getPresentCount() { return presentCount; }
        public void setPresentCount(long presentCount) { this.presentCount = presentCount; }

        public long getAbsentCount() { return absentCount; }
        public void setAbsentCount(long absentCount) { this.absentCount = absentCount; }

        public double getAttendancePercentage() { return attendancePercentage; }
        public void setAttendancePercentage(double attendancePercentage) { this.attendancePercentage = attendancePercentage; }

        public List<WeeklyDayStat> getWeeklyHistory() { return weeklyHistory; }
        public void setWeeklyHistory(List<WeeklyDayStat> weeklyHistory) { this.weeklyHistory = weeklyHistory; }
    }

    public static class DepartmentStat {
        private String department;
        private long totalStaff;
        private long presentToday;
        private double percentage;

        public DepartmentStat() {}

        public DepartmentStat(String department, long totalStaff, long presentToday, double percentage) {
            this.department = department;
            this.totalStaff = totalStaff;
            this.presentToday = presentToday;
            this.percentage = percentage;
        }

        public String getDepartment() { return department; }
        public void setDepartment(String department) { this.department = department; }

        public long getTotalStaff() { return totalStaff; }
        public void setTotalStaff(long totalStaff) { this.totalStaff = totalStaff; }

        public long getPresentToday() { return presentToday; }
        public void setPresentToday(long presentToday) { this.presentToday = presentToday; }

        public double getPercentage() { return percentage; }
        public void setPercentage(double percentage) { this.percentage = percentage; }
    }
}
