package id.kopds.kopkokobow.telemetry.instrumentation;

import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.telemetry.application.TelemetryContext;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.support.StaticMethodMatcherPointcutAdvisor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Pure Spring AOP advisor that creates child OpenTelemetry spans for application services,
 * report writers, and thermal printer operations, automatically attaching high-cardinality
 * domain context (member name, fiscal year, month, report date, loan PK, voucher, lender).
 */
@Configuration
public class ServiceObservationAdvisor {

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public static StaticMethodMatcherPointcutAdvisor kopdsServiceObservationAdvisor(
            ObjectProvider<ObservationRegistry> registryProvider
    ) {
        StaticMethodMatcherPointcutAdvisor advisor = new StaticMethodMatcherPointcutAdvisor() {
            @Override
            public boolean matches(Method method, Class<?> targetClass) {
                if (targetClass == null || !Modifier.isPublic(method.getModifiers()) || method.isSynthetic()) {
                    return false;
                }
                if (method.getDeclaringClass() == Object.class) {
                    return false;
                }
                String name = targetClass.getName();
                if (!name.startsWith("id.kopds.kopkokobow.")) {
                    return false;
                }
                if (name.contains(".telemetry.")
                        || name.endsWith(".DatabaseHealthService")
                        || name.endsWith(".DatabaseConfig")
                        || name.endsWith(".SecurityConfig")
                        || name.endsWith(".DatabaseUserDetailsService")) {
                    return false;
                }
                return name.contains(".application.")
                        || name.endsWith("ReportWriter")
                        || name.endsWith("ThermalPrinterService");
            }
        };

        MethodInterceptor interceptor = invocation -> invokeWithObservation(invocation, registryProvider);
        advisor.setAdvice(interceptor);
        return advisor;
    }

    private static Object invokeWithObservation(
            MethodInvocation invocation,
            ObjectProvider<ObservationRegistry> registryProvider
    ) throws Throwable {
        ObservationRegistry registry = registryProvider.getIfAvailable();
        if (registry == null) {
            return invocation.proceed();
        }
        Method method = invocation.getMethod();
        Class<?> targetClass = invocation.getThis() != null ? invocation.getThis().getClass() : method.getDeclaringClass();
        String simpleName = targetClass.getSimpleName();
        int cglibIdx = simpleName.indexOf("$$");
        if (cglibIdx > 0) simpleName = simpleName.substring(0, cglibIdx);

        String obsName = "kopds." + simpleName + "." + method.getName();
        Observation observation = Observation.createNotStarted(obsName, registry)
                .lowCardinalityKeyValue("kopds.component", simpleName);

        observation.start();
        try (Observation.Scope ignored = observation.openScope()) {
            tagFromParameters(method.getParameters(), invocation.getArguments());
            Object result = invocation.proceed();
            tagFromDomainObject(result);
            return result;
        } catch (Throwable ex) {
            TelemetryContext.recordError(ex, "service_error");
            observation.error(ex);
            throw ex;
        } finally {
            observation.stop();
        }
    }

    private static void tagFromParameters(Parameter[] params, Object[] args) {
        if (params == null || args == null) return;
        for (int i = 0; i < Math.min(params.length, args.length); i++) {
            Object val = args[i];
            if (val == null) continue;
            String pname = params[i].getName() == null ? "" : params[i].getName().toLowerCase(Locale.ROOT);

            if (val instanceof Integer iv) {
                if (pname.contains("fiscalyear") || pname.equals("fy") || pname.equals("year")) {
                    TelemetryContext.tag("kopds.fiscal_year", iv);
                } else if (pname.contains("month")) {
                    TelemetryContext.tag("kopds.period.month", iv);
                }
            } else if (val instanceof LocalDate ld) {
                if (pname.contains("report")) {
                    TelemetryContext.tag("kopds.report.date", ld.toString());
                } else {
                    TelemetryContext.tag("kopds.tx.date", ld.toString());
                }
            } else {
                tagFromDomainObject(val);
            }
        }
    }

    private static void tagFromDomainObject(Object obj) {
        if (obj == null) return;
        if (obj instanceof Member m) {
            TelemetryContext.tagMember(m.noAnggota() != null ? m.noAnggota().value() : null, m.nama());
        } else if (obj instanceof LoketReceiptSummary r) {
            TelemetryContext.tagMember(r.memberNoAnggota(), r.memberName());
            TelemetryContext.tagTransaction(r.payDate(), r.voucherNo(), "LOKET_COLLECTION");
        } else if (obj instanceof ThermalReceiptData t) {
            TelemetryContext.tagMember(t.noAnggota(), t.namaAnggota());
            TelemetryContext.tagTransaction(t.tglPembayaran(), t.voucherNo(), "THERMAL_RECEIPT");
        } else if (obj instanceof MemberExitInvoiceData ex) {
            TelemetryContext.tagMember(ex.noAnggota(), ex.nama());
            TelemetryContext.tagTransaction(ex.tglKeluar(), ex.bkkVoucherNo(), "MEMBER_RESIGNATION");
        } else if (obj instanceof LoanApplication la) {
            TelemetryContext.tagMember(la.noAnggota(), la.memberNama());
            TelemetryContext.tagLoan(la.noPk());
        } else if (obj instanceof JournalEntry j) {
            TelemetryContext.tagTransaction(j.entryDate(), j.voucherNo(), j.journalType());
            TelemetryContext.tag("kopds.fiscal_year", j.fiscalYear());
        } else if (obj instanceof BuktiPenerimaanKasReport bpk) {
            TelemetryContext.tagReport("bukti_penerimaan_kas", bpk.fiscalYear(), bpk.month(), bpk.tglPembukuan());
        } else if (obj instanceof DaftarPeminjamReport dp) {
            TelemetryContext.tagReport("daftar_peminjam", dp.fiscalYear(), dp.month(), dp.tglTtd());
        } else if (obj instanceof MonthlyBundleOptions opt) {
            TelemetryContext.tagReport("bundel_bulanan", opt.fiscalYear(), opt.month(), opt.tglPembukuan());
        } else if (obj instanceof KomparadorAgreementData ka) {
            TelemetryContext.tagKomparador(ka.namaPemodal(), ka.noSurat());
        }
    }
}
