package com.binitech.pdv.application.usecases;

import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.User;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class IdentityProvisioningUseCase {
  private final UserRepositoryPort users;
  private final AuthenticationGateway authentication;

  public IdentityProvisioningUseCase(
      UserRepositoryPort users, AuthenticationGateway authentication) {
    this.users = users;
    this.authentication = authentication;
  }

  public User provision(User membership, String password) {
    membership.setId(identityId(membership));
    authentication.provision(
        membership.getId(),
        membership.getUsername(),
        password,
        membership.getTenantId(),
        membership.getEmail());
    return users.save(membership);
  }

  public User link(User membership, String ownerId) {
    membership.setId(identityId(membership));
    authentication.link(membership.getId(), ownerId, membership.getTenantId());
    return users.save(membership);
  }

  private static String identityId(User membership) {
    String key = "pdv:" + membership.getTenantId() + ":" + membership.getUsername();
    return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
  }
}
