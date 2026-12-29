package com.binitech.pdv.adapters.inbound.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.domain.User;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class AuthenticatedUserProviderDisplayNameTest {

  private final UserRepositoryPort users = mock(UserRepositoryPort.class);

  private static void logIn(String userId, String username) {
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(userId, username));
  }

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("Mostra o nome cadastrado do operador no lugar do e-mail")
  void usesRegisteredName() {
    User user = new User("u1", "caixa1@example.com", null, null, "t1");
    user.setName("  Maria Souza ");
    when(users.findById("u1")).thenReturn(Optional.of(user));
    logIn("u1", "caixa1@example.com");

    assertThat(new AuthenticatedUserProvider(users).getDisplayName()).isEqualTo("Maria Souza");
  }

  @Test
  @DisplayName("Sem nome cadastrado, usa o login sem o domínio do e-mail")
  void fallsBackToLogin() {
    when(users.findById("u1"))
        .thenReturn(Optional.of(new User("u1", "caixa1@example.com", null, null, "t1")));
    logIn("u1", "caixa1@example.com");
    assertThat(new AuthenticatedUserProvider(users).getDisplayName()).isEqualTo("caixa1");

    when(users.findById("u2")).thenReturn(Optional.empty());
    logIn("u2", "dono");
    assertThat(new AuthenticatedUserProvider(users).getDisplayName()).isEqualTo("dono");
    assertThat(new AuthenticatedUserProvider().getDisplayName()).isEqualTo("dono");
  }

  @Test
  @DisplayName("Sem ninguém logado, não há nome")
  void nobodyLoggedIn() {
    assertThat(new AuthenticatedUserProvider(users).getDisplayName()).isNull();
    assertThat(User.loginName("  ")).isNull();
    assertThat(User.loginName("@estranho")).isEqualTo("@estranho");
  }
}
