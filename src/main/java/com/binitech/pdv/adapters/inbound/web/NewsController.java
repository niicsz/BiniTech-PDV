package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.NewsApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.NewsSeenDTO;
import com.binitech.pdv.application.ports.inbound.NewsUseCasePort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NewsController implements NewsApi {

  private final NewsUseCasePort news;
  private final AuthenticatedUserProvider userProvider;

  public NewsController(NewsUseCasePort news, AuthenticatedUserProvider userProvider) {
    this.news = news;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<NewsSeenDTO> getNewsSeen() {
    return ResponseEntity.ok(
        new NewsSeenDTO()
            .seenUpTo(
                news.seenUpTo(userProvider.getUserId(), userProvider.getTenantId()).orElse(null)));
  }

  @Override
  public ResponseEntity<NewsSeenDTO> markNewsSeen(NewsSeenDTO dto) {
    return ResponseEntity.ok(
        new NewsSeenDTO()
            .seenUpTo(
                news.markSeen(
                    userProvider.getUserId(), userProvider.getTenantId(), dto.getSeenUpTo())));
  }
}
