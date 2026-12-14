package com.serv.services;

import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.Locale;

/**
 * Builds the transactional emails. Texts live in {@code messages*.properties}; the language is the
 * one of the current request ({@code Accept-Language}, sent by the front from the site language),
 * English by default.
 */
@Component
@RequiredArgsConstructor
public class EmailTemplates {

    public enum Kind { VERIFY_EMAIL, RESET_PASSWORD, ADMIN_INVITATION, BACK_ONLINE, PASSWORD_CHANGED, EMAIL_CHANGED, CITY_ALERT }

    public record RenderedEmail(String subject, String html) {}

    private final MessageSource messageSource;

    public RenderedEmail render(Kind kind, String url) {
        return render(kind, url, LocaleContextHolder.getLocale());
    }

    /**
     * @param locale language of the email (emails sent outside a request use the language stored earlier)
     * @param args   values for the {0}, {1}… placeholders of the intro (escaped like the rest of the text)
     */
    public RenderedEmail render(Kind kind, String url, Locale locale, Object... args) {
        return render(kind, url, null, locale, args);
    }

    /**
     * Code confirming a new email address: sent to that address, no link (the code is typed in the account page,
     * where the change was asked).
     */
    public RenderedEmail renderEmailCode(String code, long minutes, Locale locale) {
        String html = "<html><head><meta charset=\"UTF-8\"></head><body>"
                + "<p>" + text("email.greeting", locale) + "</p>"
                + "<p>" + text("email.code.intro", locale, minutes) + "</p>"
                + "<p style='margin: 20px 0; font-size: 28px; font-weight: bold; letter-spacing: 6px;'>"
                + HtmlUtils.htmlEscape(code, "UTF-8") + "</p>"
                + "<p>" + text("email.code.ignore", locale) + "</p>"
                + "<p>" + text("email.signature", locale) + "<br>" + text("email.team", locale) + "</p>"
                + "</body></html>";
        return new RenderedEmail(messageSource.getMessage("email.code.subject", null, locale), html);
    }

    /** City alert: {0} the profile's name, {1} the city; ends with the link that stops the alert. */
    public RenderedEmail renderCityAlert(String profileUrl, String unsubscribeUrl, Locale locale, String name, String city) {
        return render(Kind.CITY_ALERT, profileUrl, unsubscribeUrl, locale, name, city);
    }

    private RenderedEmail render(Kind kind, String url, String unsubscribeUrl, Locale locale, Object... args) {
        String prefix = switch (kind) {
            case VERIFY_EMAIL -> "email.verify.";
            case RESET_PASSWORD -> "email.reset.";
            case ADMIN_INVITATION -> "email.invite.";
            case BACK_ONLINE -> "email.back.";
            case PASSWORD_CHANGED -> "email.password-changed.";
            case EMAIL_CHANGED -> "email.email-changed.";
            case CITY_ALERT -> "email.city.";
        };
        String safeUrl = HtmlUtils.htmlEscape(url, "UTF-8");
        String html = "<html><head><meta charset=\"UTF-8\"></head><body>"
                + "<p>" + text("email.greeting", locale) + "</p>"
                + "<p>" + text(prefix + "intro", locale, args) + "</p>"
                + "<p style='margin: 20px 0;'>"
                + "  <a href='" + safeUrl + "' style='background-color: #3880ff; color: white; padding: 10px 20px;"
                + " text-decoration: none; border-radius: 4px; display: inline-block;'>"
                + text(prefix + "button", locale)
                + "  </a>"
                + "</p>"
                + "<p>" + text("email.fallback", locale) + "<br>"
                + "<a href='" + safeUrl + "'>" + safeUrl + "</a></p>"
                + (kind == Kind.BACK_ONLINE ? "<p>" + text("email.back.why", locale) + "</p>" : "")
                + (unsubscribeUrl == null ? "" : "<p style='font-size: 12px; color: #666;'>" + text("email.city.why", locale, args)
                        + "<br><a href='" + HtmlUtils.htmlEscape(unsubscribeUrl, "UTF-8") + "'>"
                        + text("email.city.unsubscribe", locale) + "</a></p>")
                + "<p>" + text("email.signature", locale) + "<br>" + text("email.team", locale) + "</p>"
                + "</body></html>";
        return new RenderedEmail(messageSource.getMessage(prefix + "subject", args, locale), html);
    }

    /** Message texts are plain text: escaped before being placed in the HTML. */
    private String text(String key, Locale locale, Object... args) {
        return HtmlUtils.htmlEscape(messageSource.getMessage(key, args.length == 0 ? null : args, locale), "UTF-8");
    }
}
