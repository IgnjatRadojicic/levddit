package com.levi9.reddit.auth.service;

import com.levi9.reddit.auth.dto.AdminUserDTO;
import com.levi9.reddit.auth.dto.InternalUserDTO;
import com.levi9.reddit.auth.dto.PageDTO;
import com.levi9.reddit.auth.entity.UserRole;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.exception.NotFoundException;
import com.levi9.reddit.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserDirectoryService {
    private final UserRepository users;

    @Transactional(readOnly = true)
    public PageDTO<AdminUserDTO> list(String query, String status, UserRole role, int page, int size) {
        String pattern = query == null || query.isBlank() ? null
                : "%" + query.strip().toLowerCase(java.util.Locale.ROOT)
                        .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        var results = users.findForAdmin(pattern, status, role,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        var content = results.getContent().stream().map(u -> new AdminUserDTO(u.getId(), u.getUsername(),
                u.getEmail(), u.getFirstName(), u.getLastName(), u.getRole(), u.isBanned(), u.isDeleted(),
                u.getBanReason(), u.getBannedAt(), u.getCreatedAt())).toList();
        return new PageDTO<>(content, results.getNumber(), results.getSize(), results.getTotalElements(), results.getTotalPages());
    }

    /**
     * The address to email a user at. A banned user is still found (the ban email goes to them); a deleted one is not:
     * their account is gone, so there is no one to write to.
     */
    @Transactional(readOnly = true)
    public InternalUserDTO getForEmail(long id) {
        return users.findById(id)
                .filter(user -> !user.isDeleted())
                .map(user -> new InternalUserDTO(user.getId(), user.getUsername(), user.getEmail()))
                .orElseThrow(() -> new NotFoundException(ErrorType.USER_NOT_FOUND, "User not found"));
    }
}
