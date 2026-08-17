package com.example.ordering.user.repository;

import com.example.ordering.user.domain.Role;
import com.example.ordering.user.domain.RoleName;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {
    Optional<Role> findByName(RoleName name);
}
