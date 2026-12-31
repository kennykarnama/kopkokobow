package id.kopds.kopkokobow.ui.auth;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import id.kopds.kopkokobow.settings.application.LicenseService;
import id.kopds.kopkokobow.settings.domain.LicenseState;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore.DeviceIdentity;

@Route("lisensi")
@PageTitle("Lisensi Aplikasi | Koperasi Dana Hidup Sejahtera (DHS)")
@AnonymousAllowed
public class LicenseView extends Div implements BeforeEnterObserver {

    private final transient LicenseService licenseService;
    private final Span statusBadge = new Span();
    private final Div messageBox = new Div();
    private final Span metaText = new Span();
    private final TextField keyField = new TextField("Kunci Lisensi");

    public LicenseView(LicenseService licenseService) {
        this.licenseService = licenseService;
        addClassName("kop-login-shell");

        Div card = new Div();
        card.addClassName("kop-login-card");
        card.getStyle().set("max-width", "480px");

        Div brand = new Div();
        brand.getStyle().set("display", "flex").set("align-items", "center").set("gap", "0.85rem").set("margin-bottom", "0.85rem");
        Image logo = new Image("images/koperasi-dhs-logo.png", "Logo Koperasi DHS");
        logo.setWidth("52px");
        logo.setHeight("52px");
        logo.getStyle().set("object-fit", "contain").set("flex-shrink", "0");
        Div titleWrap = new Div();
        H2 title = new H2("Status Lisensi Aplikasi");
        title.getStyle().set("margin", "0").set("font-size", "1.25rem");
        Paragraph sub = new Paragraph("Koperasi Dana Hidup Sejahtera (DHS)");
        sub.getStyle().set("margin", "0").set("font-size", "0.82rem").set("color", "var(--kop-muted)");
        titleWrap.add(title, sub);
        brand.add(logo, titleWrap);

        statusBadge.getStyle()
                .set("display", "inline-block")
                .set("padding", "0.25rem 0.65rem")
                .set("border-radius", "999px")
                .set("font-size", "0.78rem")
                .set("font-weight", "700")
                .set("margin-bottom", "0.65rem");

        messageBox.getStyle()
                .set("background", "#fef2f2")
                .set("border", "1px solid #fecaca")
                .set("color", "#991b1b")
                .set("border-radius", "8px")
                .set("padding", "0.75rem 0.9rem")
                .set("font-size", "0.86rem")
                .set("line-height", "1.45")
                .set("margin-bottom", "0.75rem");

        metaText.getStyle()
                .set("display", "block")
                .set("font-size", "0.78rem")
                .set("color", "var(--kop-muted)")
                .set("margin-bottom", "0.85rem");

        DeviceIdentity dev = licenseService.currentDevice();
        Div deviceBox = new Div();
        deviceBox.getStyle()
                .set("background", "#f8fafc")
                .set("border", "1px solid var(--kop-border)")
                .set("border-radius", "8px")
                .set("padding", "0.6rem 0.8rem")
                .set("font-size", "0.76rem")
                .set("margin-bottom", "0.9rem")
                .set("font-family", "ui-monospace, SFMono-Regular, Menlo, Consolas, monospace")
                .set("word-break", "break-all");
        deviceBox.setText("Perangkat: " + dev.deviceLabel() + " | Device ID: " + dev.deviceId());

        keyField.setWidthFull();
        keyField.setPlaceholder("KOPDS-XXXX-XXXX-XXXX-XXXX");
        keyField.setValue(licenseService.currentLicenseKey());

        Button activateBtn = new Button("Aktifkan Lisensi", VaadinIcon.KEY.create(), e -> {
            try {
                LicenseState next = licenseService.activateLicenseKey(keyField.getValue(), "license-ui");
                renderState(next);
                if (next.isAllowed()) {
                    Notification.show("Lisensi berhasil diverifikasi! Membuka aplikasi...", 3500, Notification.Position.TOP_END)
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                    UI.getCurrent().navigate("");
                } else {
                    Notification.show(next.message(), 5500, Notification.Position.TOP_CENTER)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 4500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        activateBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button recheckBtn = new Button("Periksa Ulang Lisensi", VaadinIcon.REFRESH.create(), e -> {
            LicenseState next = licenseService.refreshNow();
            renderState(next);
            if (next.isAllowed()) {
                Notification.show("Lisensi aktif kembali!", 3500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                UI.getCurrent().navigate("");
            } else {
                Notification.show(next.status().label() + ": " + next.message(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_WARNING);
            }
        });

        HorizontalLayout actions = new HorizontalLayout(recheckBtn, activateBtn);
        actions.setWidthFull();
        actions.getStyle().set("margin-top", "0.75rem").set("justify-content", "flex-end").set("flex-wrap", "wrap");

        card.add(brand, statusBadge, messageBox, metaText, deviceBox, keyField, actions);
        add(card);

        renderState(licenseService.currentState());
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        LicenseState state = licenseService.currentState();
        if (!licenseService.isEnforced() || state.isAllowed()) {
            event.forwardTo("");
            return;
        }
        renderState(state);
    }

    private void renderState(LicenseState st) {
        statusBadge.setText(st.status().label());
        if (st.isAllowed()) {
            statusBadge.getStyle().set("background", "#dcfce7").set("color", "#166534");
            messageBox.getStyle().set("background", "#f0fdf4").set("border-color", "#bbf7d0").set("color", "#166534");
            messageBox.setText("Lisensi aktif dan terverifikasi.");
        } else {
            statusBadge.getStyle().set("background", "#fee2e2").set("color", "#991b1b");
            messageBox.getStyle().set("background", "#fef2f2").set("border-color", "#fecaca").set("color", "#991b1b");
            messageBox.setText(st.message() == null || st.message().isBlank()
                    ? "Akses aplikasi sementara dibatasi karena status lisensi."
                    : st.message());
        }
        String exp = st.expiresAt() == null ? "-" : st.expiresAt().toString();
        metaText.setText("ID Lisensi: " + st.licenseId() + "  •  Berlaku s/d: " + exp
                + "  •  Perangkat: " + st.activeDevices() + " / " + st.maxDevices());
    }
}
