package com.binitech.pdv.adapters.inbound.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.pdv.adapters.inbound.web.generated.model.DeliveryScheduleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PlaceDeliveryOrderDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PublicDeliveryProductDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.PublicDeliveryStoreDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.UpdateDeliverySettingsDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.WeekDayDTO;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort.PublicStore;
import com.binitech.pdv.domain.DeliverySchedule;
import com.binitech.pdv.domain.DeliveryStore;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Tenant;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DeliveryScheduleWebMapperTest {

  private final DeliveryWebMapper mapper =
      new DeliveryWebMapper(new ImageUrlResolver("", "/api/public/images"));

  private static DeliverySchedule schedule(boolean enabled) {
    return new DeliverySchedule(
        enabled,
        48,
        20,
        LocalTime.of(7, 30),
        LocalTime.of(19, 0),
        EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.FRIDAY));
  }

  private PublicDeliveryStoreDTO publicStore(boolean scheduleEnabled) {
    DeliveryStore store = DeliveryStore.defaults("t1");
    store.setSchedule(schedule(scheduleEnabled));
    Product cake = new Product();
    cake.setId("bolo");
    cake.setDescription("Bolo");
    cake.setPreorder(true);
    Product soda = new Product();
    soda.setId("guarana");
    soda.setDescription("Guaraná");
    return mapper.toDto(new PublicStore(new Tenant(), store, List.of(cake, soda), false));
  }

  @Test
  @DisplayName("O cardápio público só mostra as encomendas quando a loja liga")
  void exposesScheduleOnlyWhenEnabled() {
    PublicDeliveryStoreDTO open = publicStore(true);
    assertThat(open.getSchedule().getMinHours()).isEqualTo(48);
    assertThat(open.getSchedule().getOpensAt()).isEqualTo("07:30");
    assertThat(open.getSchedule().getClosesAt()).isEqualTo("19:00");
    assertThat(open.getSchedule().getDays())
        .containsExactly(WeekDayDTO.FRIDAY, WeekDayDTO.SATURDAY);
    assertThat(open.getProducts())
        .extracting(PublicDeliveryProductDTO::getPreorder)
        .containsExactly(true, false);

    PublicDeliveryStoreDTO closed = publicStore(false);
    assertThat(closed.getSchedule()).isNull();
    assertThat(closed.getProducts())
        .extracting(PublicDeliveryProductDTO::getPreorder)
        .containsExactly(false, false);
  }

  @Test
  @DisplayName("Configuração sem o bloco de encomendas não mexe no que está salvo")
  void keepsScheduleAbsent() {
    UpdateDeliverySettingsDTO dto = new UpdateDeliverySettingsDTO();
    assertThat(mapper.toDomain(dto).hasSchedule()).isFalse();

    dto.setSchedule(
        new DeliveryScheduleDTO()
            .enabled(true)
            .minHours(48)
            .maxDays(20)
            .opensAt("07:30")
            .closesAt("19:00")
            .days(List.of(WeekDayDTO.SATURDAY, WeekDayDTO.FRIDAY)));
    assertThat(mapper.toDomain(dto).getSchedule()).isEqualTo(schedule(true));
  }

  @Test
  @DisplayName("O horário do pedido chega como instante, seja qual for o fuso enviado")
  void readsScheduledFor() {
    PlaceDeliveryOrderDTO dto = new PlaceDeliveryOrderDTO();
    assertThat(mapper.toRequest(dto).scheduledFor()).isNull();

    dto.setScheduledFor(OffsetDateTime.parse("2026-12-19T15:00:00-03:00"));
    assertThat(mapper.toRequest(dto).scheduledFor())
        .isEqualTo(Instant.parse("2026-12-19T18:00:00Z"));
  }
}
