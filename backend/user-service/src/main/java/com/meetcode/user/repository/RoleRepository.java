package com.meetcode.user.repository;
import com.meetcode.user.domain.Role;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
public interface RoleRepository extends JpaRepository<Role, Short> {
    Optional<Role> findByName(String name);
}
