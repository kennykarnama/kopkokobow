package id.kopds.kopkokobow.ui.auth;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.login.LoginForm;
import com.vaadin.flow.component.login.LoginI18n;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

import java.util.List;
import java.util.Map;

@Route("login")
@PageTitle("Masuk | Koperasi Dana Hidup Sejahtera (DHS)")
@AnonymousAllowed
public class LoginView extends Div implements BeforeEnterObserver {

    private final LoginForm loginForm = new LoginForm();
    private final Div alertBox = new Div();

    public LoginView() {
        addClassName("kop-login-shell");

        Div card = new Div();
        card.addClassName("kop-login-card");

        Div brand = new Div();
        brand.getStyle().set("display", "flex").set("align-items", "center").set("gap", "0.85rem").set("margin-bottom", "0.75rem");
        Image logo = new Image("images/koperasi-dhs-logo.png", "Logo Koperasi Dana Hidup Sejahtera (DHS)");
        logo.setWidth("56px");
        logo.setHeight("56px");
        logo.getStyle().set("object-fit", "contain").set("flex-shrink", "0");
        Div titleWrap = new Div();
        H2 title = new H2("Koperasi DHS");
        title.getStyle().set("margin", "0").set("font-size", "1.35rem");
        Paragraph sub = new Paragraph("Koperasi Dana Hidup Sejahtera (DHS)");
        sub.getStyle().set("margin", "0").set("font-size", "0.82rem").set("color", "var(--kop-muted)");
        titleWrap.add(title, sub);
        brand.add(logo, titleWrap);

        alertBox.setVisible(false);
        alertBox.getStyle()
                .set("padding", "0.65rem 0.85rem")
                .set("border-radius", "8px")
                .set("font-size", "0.84rem")
                .set("line-height", "1.4")
                .set("margin-bottom", "0.65rem");

        LoginI18n i18n = LoginI18n.createDefault();
        i18n.getForm().setTitle("Masuk ke Aplikasi");
        i18n.getForm().setUsername("Username");
        i18n.getForm().setPassword("Kata Sandi");
        i18n.getForm().setSubmit("Masuk");
        i18n.getErrorMessage().setTitle("Login gagal");
        i18n.getErrorMessage().setMessage("Username atau kata sandi salah. Silakan coba lagi.");
        loginForm.setI18n(i18n);
        loginForm.setAction("login");
        loginForm.setForgotPasswordButtonVisible(false);

        card.add(brand, alertBox, loginForm);
        add(card);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        QueryParameters qp = event.getLocation().getQueryParameters();
        Map<String, List<String>> params = qp.getParameters();
        boolean hasError = params.containsKey("error");
        loginForm.setError(hasError);

        if (params.containsKey("alreadyActive")) {
            String device = params.getOrDefault("device", List.of("perangkat lain")).stream()
                    .findFirst().orElse("perangkat lain");
            showAlert("Akun ini sedang aktif di perangkat lain (" + device
                    + "). Silakan keluar dari perangkat tersebut terlebih dahulu sebelum masuk di sini.", true);
        } else if (params.containsKey("kicked")) {
            showAlert("Sesi Anda telah diakhiri karena akun masuk di perangkat lain atau diputus oleh Ketua.", true);
        } else if (params.containsKey("locked")) {
            showAlert("Terlalu banyak percobaan login gagal. Akun dikunci sementara selama 5 menit.", true);
        } else if (params.containsKey("expired")) {
            showAlert("Sesi Anda berakhir karena tidak aktif. Silakan masuk kembali.", false);
        } else {
            alertBox.setVisible(false);
        }
    }

    private void showAlert(String message, boolean error) {
        alertBox.setText(message);
        if (error) {
            alertBox.getStyle()
                    .set("background", "#fef2f2")
                    .set("border", "1px solid #fecaca")
                    .set("color", "#991b1b");
        } else {
            alertBox.getStyle()
                    .set("background", "#fffbeb")
                    .set("border", "1px solid #fde68a")
                    .set("color", "#92400e");
        }
        alertBox.setVisible(true);
    }
}
