package com.url.shortly.identity.service.impl;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

import com.url.shortly.admin.dto.AdminUserView;
import com.url.shortly.admin.service.AdminService.AdminUserData;
import com.url.shortly.admin.service.AdminUserPort;
import com.url.shortly.admin.support.AdminPaging;
import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.shared.domain.UserStatus;
import com.url.shortly.shared.error.exceptions.AdminResourceNotFoundException;

/** Implements the admin user port with identity's own persistence model. */
@Service
public class AdminUserAdapter implements AdminUserPort {

    private final AppUserRepository users;

    public AdminUserAdapter(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public AdminUserData list(int page, int size) {
        Page<AppUser> result = users.findAll(AdminPaging.request(page, size));
        return new AdminUserData(
                result.getContent().stream()
                        .map(u -> new AdminUserView(u.getId(), u.getEmail(), u.getDisplayName(),
                                u.getRole(), u.getStatus(), u.getCreatedAt()))
                        .toList(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public UserStatus setStatus(Long userId, UserStatus status) {
        AppUser user = users.findById(userId)
                .orElseThrow(() -> new AdminResourceNotFoundException("User"));
        UserStatus previous = user.getStatus();
        user.setStatus(status);
        users.saveAndFlush(user);
        return previous;
    }

    @Override
    public long count() {
        return users.count();
    }

    @Override
    public long countByStatus(UserStatus status) {
        return users.countByStatus(status);
    }
}
