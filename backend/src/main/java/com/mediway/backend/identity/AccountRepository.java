package com.mediway.backend.identity;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByEmail(String email);
    boolean existsByEmail(String email);
    List<Account> findByRoleOrderByIdAsc(Account.Role role);
    List<Account> findByRoleAndEnabledTrueOrderByIdAsc(Account.Role role);
    Optional<Account> findByRoleAndProfileId(Account.Role role, Long profileId);
    boolean existsByRoleAndProfileIdAndEnabledTrue(Account.Role role, Long profileId);
    Page<Account> findAllByOrderByIdAsc(Pageable pageable);
}
