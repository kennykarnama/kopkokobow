package id.kopds.kopkokobow;

import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class PolicySettingsTest {

    @Autowired
    private PolicySettingsService policyService;

    @Test
    void invalidShuRatioSumThrowsDomainException() {
        KoperasiPolicy current = policyService.loadPolicy();
        assertThrows(DomainException.class, () -> new KoperasiPolicy(
                current.simpananPokok(), current.wajibBulanan(), current.daukBulanan(),
                current.minSaldoSukarela(), current.admPenarikanSukarela(), current.crpjakMode(),
                current.bungaRegulerPersen(), current.bungaJangkaPendekPersen(), current.metodeBunga(),
                current.admPinjamanPersen(), current.swkPinjamanPersen(),
                current.asuransiPinjamanPersen(),
                current.admPerBulanPersen(), current.admMinPersen(), current.admMaxPersen(),
                current.crppuPerBulanPersen(), current.crppuMinPersen(), current.crppuMaxPersen(),
                current.batasAccKetua(),
                50.0, 50.0, 10.0, 0, 0, 0, 0, 0, 0 // sums to 110%
        ));
    }

    @Test
    void defaultDhsShuRatiosAndProvisionRatesLoadCorrectly() {
        KoperasiPolicy p = policyService.loadPolicy();
        assertEquals(20.0, p.shuJasaModal());
        assertEquals(20.0, p.shuJasaAnggota());
        assertEquals(40.0, p.shuDanaCadangan());
        assertEquals(5.0, p.shuDanaPengurus());
        assertEquals(5.0, p.shuDanaKaryawan());
        assertEquals(5.0, p.shuDanaPendidikan());
        assertEquals(2.5, p.shuDanaSosial());
        assertEquals(2.5, p.shuDanaPembDaerah());
        assertEquals(0.0, p.shuPenyisihanInsentif());
        assertEquals(100.0, p.totalShuPercent(), 0.001);
        assertEquals(0.5, p.shuPphFinalPersen());
        assertEquals(0.3, p.shuInsentifPpPersen());
        assertEquals(1.5, p.bungaRegulerPersen());
        assertEquals(3.0, p.bungaJangkaPendekPersen());
    }

    @Test
    void policyUpdatesPersistAndCrppuScalesByTenor() {
        KoperasiPolicy current = policyService.loadPolicy();
        assertEquals(1.0, current.calculateCrppuPercent(10));
        assertEquals(1.5, current.calculateCrppuPercent(15));
        assertEquals(2.0, current.calculateCrppuPercent(20));
        assertEquals(3.0, current.calculateCrppuPercent(30));
        assertEquals(6.0, current.calculateCrppuPercent(60));
        assertEquals(6.0, current.calculateCrppuPercent(80)); // capped at max 6%
        assertEquals(1.0, current.calculateCrppuPercent(3));  // floored at min 1%

        // Administrasi Pinjaman Uang = tenor / 10, clamped [1%, 4%]
        assertEquals(1.0, current.calculateAdmPinjamanPercent(6));
        assertEquals(1.0, current.calculateAdmPinjamanPercent(10));
        assertEquals(1.5, current.calculateAdmPinjamanPercent(15));
        assertEquals(2.0, current.calculateAdmPinjamanPercent(20));
        assertEquals(3.0, current.calculateAdmPinjamanPercent(30));
        assertEquals(4.0, current.calculateAdmPinjamanPercent(40));
        assertEquals(4.0, current.calculateAdmPinjamanPercent(60));

        KoperasiPolicy updated = new KoperasiPolicy(
                current.simpananPokok(), Money.of(20_000), Money.of(20_000),
                current.minSaldoSukarela(), current.admPenarikanSukarela(), current.crpjakMode(),
                1.75, 2.0, current.metodeBunga(),
                current.admPinjamanPersen(), current.swkPinjamanPersen(),
                current.asuransiPinjamanPersen(),
                current.admPerBulanPersen(), current.admMinPersen(), current.admMaxPersen(),
                current.crppuPerBulanPersen(), current.crppuMinPersen(), current.crppuMaxPersen(),
                current.batasAccKetua(),
                current.shuJasaModal(), current.shuJasaAnggota(), current.shuDanaCadangan(),
                current.shuDanaPengurus(), current.shuDanaKaryawan(), current.shuDanaPendidikan(),
                current.shuDanaSosial(), current.shuDanaPembDaerah(), current.shuPenyisihanInsentif()
        );
        policyService.savePolicy(updated);

        KoperasiPolicy reloaded = policyService.loadPolicy();
        assertEquals(Money.of(20_000), reloaded.wajibBulanan());
        assertEquals(1.75, reloaded.bungaRegulerPersen());
        assertEquals(2.0, reloaded.bungaJangkaPendekPersen());
    }
}
