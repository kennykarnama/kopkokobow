package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import id.kopds.kopkokobow.shared.domain.Money;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Vaadin TextField tailored for exact Indonesian Rupiah input with live
 * dot-grouping (e.g. {@code 18.000.000}) and a flush {@code ,-} suffix.
 */
public class RupiahField extends TextField {

    public static final int MAX_DIGITS = 15;

    private static final DecimalFormatSymbols ID_SYMBOLS = createSymbols();

    private boolean allowNegative;

    private static DecimalFormatSymbols createSymbols() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("id-ID"));
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        return symbols;
    }

    public RupiahField() {
        this(null, 0L, false);
    }

    public RupiahField(String label) {
        this(label, 0L, false);
    }

    public RupiahField(String label, long initialRupiah) {
        this(label, initialRupiah, false);
    }

    private RupiahField(String label, long initialRupiah, boolean compact) {
        super();
        if (label != null && !label.isBlank()) {
            setLabel(label);
        }
        addClassName("kop-rupiah-field");
        if (compact) {
            addClassName("kop-rupiah-compact");
        } else {
            Span prefix = new Span("Rp");
            prefix.addClassName("kop-rupiah-prefix");
            setPrefixComponent(prefix);
        }
        Span suffix = new Span(",-");
        suffix.addClassName("kop-rupiah-suffix");
        setSuffixComponent(suffix);

        setValueChangeMode(ValueChangeMode.EAGER);
        setValueChangeTimeout(200);
        getElement().setAttribute("data-allow-negative", "false");
        setRupiah(initialRupiah);

        addAttachListener(e -> attachClientFormatter());
    }

    /**
     * Compact variant for narrow Grid cells: omits the {@code Rp} prefix while
     * keeping dot-grouping and the trailing {@code ,-} suffix.
     */
    public static RupiahField compact(long initialRupiah) {
        return new RupiahField(null, initialRupiah, true);
    }

    public boolean isAllowNegative() {
        return allowNegative;
    }

    public void setAllowNegative(boolean allowNegative) {
        this.allowNegative = allowNegative;
        getElement().setAttribute("data-allow-negative", String.valueOf(allowNegative));
        getElement().executeJs(
                "const inp = this.inputElement || this.querySelector('input');"
                        + "if (inp) inp.setAttribute('inputmode', $0 ? 'text' : 'numeric');",
                allowNegative
        );
    }

    public long getRupiah() {
        return parseRupiah(getValue(), allowNegative);
    }

    public Money getMoney() {
        return Money.of(getRupiah());
    }

    public void setRupiah(long rupiah) {
        long eff = allowNegative ? rupiah : Math.max(0L, rupiah);
        super.setValue(formatDigits(eff));
    }

    public void setMoney(Money money) {
        setRupiah(money == null ? 0L : money.rupiah());
    }

    public static String formatDigits(long rupiah) {
        DecimalFormat df = new DecimalFormat("#,##0", ID_SYMBOLS);
        return df.format(rupiah);
    }

    public static long parseRupiah(String raw, boolean allowNegative) {
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        String trimmed = raw.trim();
        boolean neg = allowNegative && trimmed.startsWith("-");
        // Strip Indonesian trailing ",-" or 1-2 digit decimals ONLY (preserve 3-digit US comma groups).
        String cleaned = trimmed.replaceFirst(",(?:-|\\d{1,2})\\s*$", "");
        String digits = cleaned.replaceAll("\\D", "");
        digits = digits.replaceFirst("^0+(?=\\d)", "");
        if (digits.isEmpty()) {
            return 0L;
        }
        if (digits.length() > MAX_DIGITS) {
            digits = digits.substring(0, MAX_DIGITS);
        }
        long abs = Long.parseLong(digits);
        return neg && abs != 0L ? -abs : abs;
    }

    private void attachClientFormatter() {
        getElement().executeJs("""
                const el = this;
                if (el.__kopRupiahBound) return;
                el.__kopRupiahBound = true;
                const inp = el.inputElement || el.querySelector('input');
                if (!inp) return;

                const MAX_DIGITS = 15;
                const isAllowNeg = () => el.getAttribute('data-allow-negative') === 'true';

                inp.setAttribute('autocomplete', 'off');
                inp.setAttribute('inputmode', isAllowNeg() ? 'text' : 'numeric');

                function formatRaw(raw, allowNeg) {
                    if (!raw) return '';
                    const trimmed = String(raw).trim();
                    const neg = allowNeg && trimmed.startsWith('-');
                    const cleaned = trimmed.replace(/,(?:-|\\d{1,2})\\s*$/, '');
                    let digits = cleaned.replace(/\\D/g, '');
                    digits = digits.replace(/^0+(?=\\d)/, '');
                    if (digits.length > MAX_DIGITS) {
                        digits = digits.slice(0, MAX_DIGITS);
                    }
                    if (!digits) {
                        return neg ? '-' : '';
                    }
                    const grouped = digits.replace(/\\B(?=(\\d{3})+(?!\\d))/g, '.');
                    return (neg && digits !== '0') ? ('-' + grouped) : grouped;
                }

                function countTokensBefore(str, pos, allowNeg) {
                    let count = 0;
                    let sawNeg = false;
                    let sawNonZeroDigit = false;
                    for (let i = 0; i < Math.min(pos, str.length); i++) {
                        const ch = str[i];
                        if (allowNeg && !sawNeg && count === 0 && ch === '-') {
                            sawNeg = true;
                            count++;
                        } else if (ch >= '0' && ch <= '9') {
                            if (ch !== '0') {
                                sawNonZeroDigit = true;
                                count++;
                            } else if (sawNonZeroDigit) {
                                count++;
                            }
                        }
                    }
                    return count;
                }

                function caretForTokenCount(formatted, targetTokens) {
                    if (targetTokens <= 0) return 0;
                    let count = 0;
                    for (let i = 0; i < formatted.length; i++) {
                        const ch = formatted[i];
                        if (ch === '-' || (ch >= '0' && ch <= '9')) {
                            count++;
                            if (count >= targetTokens) {
                                return i + 1;
                            }
                        }
                    }
                    return formatted.length;
                }

                function applyFormattedValue(raw, selStart) {
                    const allowNeg = isAllowNeg();
                    const tokens = countTokensBefore(raw, selStart == null ? raw.length : selStart, allowNeg);
                    const formatted = formatRaw(raw, allowNeg);
                    if (inp.value !== formatted) {
                        inp.value = formatted;
                        el.value = formatted;
                    }
                    let newCaret = caretForTokenCount(formatted, tokens);
                    if (tokens === 0 && formatted === '0') {
                        newCaret = 0;
                    }
                    try {
                        inp.setSelectionRange(newCaret, newCaret);
                    } catch (_) {}
                }

                inp.addEventListener('keydown', (e) => {
                    if (e.ctrlKey || e.metaKey || e.altKey) return;
                    const pos = inp.selectionStart;
                    const end = inp.selectionEnd;
                    if (pos == null || end == null || pos !== end) return;
                    const val = inp.value;

                    if (e.key === 'Backspace' && pos > 1 && val[pos - 1] === '.') {
                        e.preventDefault();
                        const nextRaw = val.slice(0, pos - 2) + val.slice(pos);
                        applyFormattedValue(nextRaw, pos - 2);
                        inp.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                    } else if (e.key === 'Delete' && pos < val.length - 1 && val[pos] === '.') {
                        e.preventDefault();
                        const nextRaw = val.slice(0, pos) + val.slice(pos + 2);
                        applyFormattedValue(nextRaw, pos);
                        inp.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                    }
                });

                inp.addEventListener('input', () => {
                    const allowNeg = isAllowNeg();
                    const raw = inp.value;
                    const formatted = formatRaw(raw, allowNeg);
                    if (raw !== formatted) {
                        const sel = inp.selectionStart;
                        applyFormattedValue(raw, sel);
                    }
                });

                inp.addEventListener('focus', () => {
                    if (inp.value === '0') {
                        requestAnimationFrame(() => {
                            try { inp.select(); } catch (_) {}
                        });
                    }
                });

                inp.addEventListener('blur', () => {
                    if (inp.value === '' || inp.value === '-') {
                        inp.value = '0';
                        el.value = '0';
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                });
                """);
    }
}
