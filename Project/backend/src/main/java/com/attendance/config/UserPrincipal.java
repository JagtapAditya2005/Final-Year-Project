package com.attendance.config;

import com.attendance.entity.Role;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class UserPrincipal implements UserDetails {

    private final Long userId;
    private final String username;
    private final String email;
    private final String mobileNumber;
    private final String password;
    private final Role role;
    private final boolean enabled;
    private final boolean mobileVerified;
    private final boolean mustChangePassword;
    private final int tokenVersion;
    private final Long staffProfileId;
    private final String staffCode;
    private final String fullName;
    private final Collection<? extends GrantedAuthority> authorities;

    public UserPrincipal(User user, StaffProfile staffProfile) {
        this.userId = user.getId();
        this.username = user.getUsername();
        this.email = user.getEmail();
        this.mobileNumber = user.getMobileNumber();
        this.password = user.getPasswordHash();
        this.role = user.getRole();
        this.enabled = user.isEnabled();
        this.mobileVerified = user.isMobileVerified();
        this.mustChangePassword = user.isMustChangePassword();
        this.tokenVersion = user.getTokenVersion();
        this.authorities = Collections.singletonList(new SimpleGrantedAuthority(user.getRole().name()));

        if (staffProfile != null) {
            this.staffProfileId = staffProfile.getId();
            this.staffCode = staffProfile.getStaffCode();
            this.fullName = staffProfile.getFullName();
        } else {
            this.staffProfileId = null;
            this.staffCode = null;
            this.fullName = user.getUsername();
        }
    }

    public Long getUserId() { return userId; }
    public String getEmail() { return email; }
    public String getMobileNumber() { return mobileNumber; }
    public Role getRole() { return role; }
    public boolean isMobileVerified() { return mobileVerified; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public int getTokenVersion() { return tokenVersion; }
    public Long getStaffProfileId() { return staffProfileId; }
    public String getStaffCode() { return staffCode; }
    public String getFullName() { return fullName; }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
