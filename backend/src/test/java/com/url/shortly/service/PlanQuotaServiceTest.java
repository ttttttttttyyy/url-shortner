package com.url.shortly.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.url.shortly.Entities.LinkStatus;
import com.url.shortly.Repository.LinkRepository;
import com.url.shortly.config.AppProperties;
import com.url.shortly.enums.PlanTier;
import com.url.shortly.service.exeptions.PlanQuotaExceededException;
import com.url.shortly.service.imp.PlanQuotaServiceImp;

/** FR-19: configured link quotas by plan tier. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PlanQuotaServiceTest {

    @Mock
    private LinkRepository links;

    private PlanQuotaServiceImp service;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties(
                "https://sho.rt", null, null, null, null,
                new AppProperties.Plans(
                        new AppProperties.Plans.Plan(2, false, false, false, false),
                        new AppProperties.Plans.Plan(-1, true, true, true, true)),
                new AppProperties.Analytics(Duration.ofHours(24), 365, "country", true),
                null);
        service = new PlanQuotaServiceImp(links, properties);
    }

    @Test
    @DisplayName("A free account can create links up to its configured maximum")
    void freeQuota() {
        when(links.countByOwnerIdAndStatusNot(7L, LinkStatus.DELETED)).thenReturn(1L);

        PlanQuotaService.QuotaStatus status = service.linkQuota(7L, PlanTier.FREE);
        assertThat(status.used()).isEqualTo(1);
        assertThat(status.limit()).isEqualTo(2);
        assertThat(status.unlimited()).isFalse();
        service.checkLinkCreation(7L, PlanTier.FREE);
    }

    @Test
    @DisplayName("At the limit, creation is refused with the configured ceiling")
    void freeQuotaEnforced() {
        when(links.countByOwnerIdAndStatusNot(7L, LinkStatus.DELETED)).thenReturn(2L);

        assertThatThrownBy(() -> service.checkLinkCreation(7L, PlanTier.FREE))
                .isInstanceOf(PlanQuotaExceededException.class)
                .hasMessageContaining("2")
                .extracting(ex -> ((PlanQuotaExceededException) ex).limit())
                .isEqualTo(2);
    }

    @Test
    @DisplayName("Missing plan configuration fails fast instead of creating a zero quota")
    void missingPlanConfigFailsFast() {
        AppProperties empty = new AppProperties(
                "https://sho.rt", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> new PlanQuotaServiceImp(mock(LinkRepository.class), empty))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.plans");
    }

    @Test
    @DisplayName("Paid accounts and guests have no link-count quota")
    void unlimitedTiers() {
        PlanQuotaService.QuotaStatus paid = service.linkQuota(7L, PlanTier.PAID);
        assertThat(paid.unlimited()).isTrue();
        assertThat(paid.limit()).isEqualTo(-1);
        service.checkLinkCreation(7L, PlanTier.PAID);

        PlanQuotaService.QuotaStatus guest = service.linkQuota(null, PlanTier.GUEST);
        assertThat(guest.unlimited()).isTrue();
        service.checkLinkCreation(null, PlanTier.GUEST);
    }
}
