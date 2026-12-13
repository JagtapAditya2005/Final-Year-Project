package com.attendance.service;

import com.attendance.config.UserPrincipal;
import com.attendance.entity.StaffProfile;
import com.attendance.entity.User;
import com.attendance.repository.StaffProfileRepository;
import com.attendance.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final StaffProfileRepository staffProfileRepository;

    public CustomUserDetailsService(UserRepository userRepository, StaffProfileRepository staffProfileRepository) {
        this.userRepository = userRepository;
        this.staffProfileRepository = staffProfileRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String usernameOrEmail) throws UsernameNotFoundException {
        String normalized = usernameOrEmail != null ? usernameOrEmail.trim() : "";
        User user = userRepository.findByUsername(normalized)
                .or(() -> userRepository.findByEmail(normalized.toLowerCase()))
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials."));

        StaffProfile profile = staffProfileRepository.findByUserId(user.getId()).orElse(null);
        return new UserPrincipal(user, profile);
    }
}
