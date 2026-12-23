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
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

@Route("login")
@PageTitle("Masuk | Koperasi DS (kopkokobow)")
@AnonymousAllowed
public class LoginView extends Div implements BeforeEnterObserver {

    private final LoginForm loginForm = new LoginForm();

    public LoginView() {
        addClassName("kop-login-shell");

        Div card = new Div();
        card.addClassName("kop-login-card");

        Div brand = new Div();
        brand.getStyle().set("display", "flex").set("align-items", "center").set("gap", "0.85rem").set("margin-bottom", "0.75rem");
        Image logo = new Image("images/cute-dog.svg", "Logo Koperasi DS");
        logo.setWidth("54px");
        logo.setHeight("54px");
        logo.getStyle().set("border-radius", "14px").set("flex-shrink", "0").set("box-shadow", "0 4px 12px rgba(30,58,138,0.2)");
        Div titleWrap = new Div();
        H2 title = new H2("Koperasi DS");
        title.getStyle().set("margin", "0").set("font-size", "1.35rem");
        Paragraph sub = new Paragraph("Dana Hidup Sejahtera • CockroachDB");
        sub.getStyle().set("margin", "0").set("font-size", "0.82rem").set("color", "var(--kop-muted)");
        titleWrap.add(title, sub);
        brand.add(logo, titleWrap);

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

        Div hint = new Div();
        hint.addClassName("kop-hint-box");
        hint.add(new Span("Akun lokal default (sandi: 123456): "));
        Span users = new Span("bendahara, kasir, ketua, sekretaris, pengawas");
        users.getStyle().set("font-weight", "600").set("color", "var(--kop-text)");
        hint.add(users);

        card.add(brand, loginForm, hint);
        add(card);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        boolean hasError = event.getLocation().getQueryParameters().getParameters().containsKey("error");
        loginForm.setError(hasError);
    }
}
