package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.User;
import com.binitech.pdv.utils.enums.Role;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class AuthenticatedUserProvider {

  private final UserRepositoryPort users;

  public AuthenticatedUserProvider() {
    this(null);
  }

  @Autowired
  public AuthenticatedUserProvider(UserRepositoryPort users) {
    this.users = users;
  }

  public String getDisplayName() {
    String username = getUsername();
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (users == null || auth == null || !(auth.getPrincipal() instanceof String userId)) {
      return User.loginName(username);
    }
    return users
        .findById(userId)
        .map(User::displayName)
        .filter(name -> !name.isBlank())
        .orElseGet(() -> User.loginName(username));
  }

  public String getUserId() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || auth.getPrincipal() == null) {
      throw new IllegalStateException("Usuário não autenticado.");
    }
    return (String) auth.getPrincipal();
  }

  public String getUsername() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null) {
      return null;
    }
    Object credentials = auth.getCredentials();
    return credentials instanceof String username ? username : null;
  }

  public String getTenantId() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null) {
      return null;
    }
    Object details = auth.getDetails();
    return details instanceof String tenantId ? tenantId : null;
  }

  public Role getUserRole() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null) {
      return Role.OPERATOR;
    }
    String role =
        auth.getAuthorities().stream()
            .findFirst()
            .map(a -> a.getAuthority().replace("ROLE_", ""))
            .orElse("OPERATOR");
    return Role.valueOf(role);
  }
}
