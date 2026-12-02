package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.client.Email;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import org.springframework.web.util.HtmlUtils;

/**
 * Notification email content: subject, HTML body and a plain-text body. HTML in the frontend's dark theme, built with
 * tables and inline styles because email clients ignore most modern CSS. Every value that comes from a person (the
 * username, the ban reason) is HTML-escaped, so it can never add markup or links to an email sent from our address.
 * The subject and the text body are not HTML, so they use the values as written.
 */
@Component
public class EmailTemplates {
    private final String publicUrl;

    EmailTemplates(@Value("${app.public-url}") String publicUrl) {
        this.publicUrl = publicUrl;
    }

    public Email welcome(String username) {
        String name = HtmlUtils.htmlEscape(username);
        return new Email(
                "Welcome to levddit, " + username,
                layout("Welcome to levddit, %s!".formatted(name), """
                        <p style="margin:0 0 16px">Your account is ready. Join a few communities, share a post, and
                        vote on what you like: your feed fills up with what your communities are talking about.</p>
                        """, "Open levddit"),
                """
                Welcome to levddit, %s!

                Your account is ready. Join a few communities, share a post, and vote on what you like:
                your feed fills up with what your communities are talking about.

                Open levddit: %s
                """.formatted(username, publicUrl));
    }

    public Email verification(String email, String code) {
        String verificationUrl = publicUrl + "/signup?verify=1&email="
                + URLEncoder.encode(email, StandardCharsets.UTF_8);
        return new Email(
                "Your levddit verification code",
                layout("Verify your email address", """
                        <p style="margin:0 0 16px">Enter this code to verify your email address:</p>
                        <p style="margin:0 0 16px;font-size:30px;font-weight:700;letter-spacing:8px;color:#ffffff">%s</p>
                        <p style="margin:0 0 16px">The code expires in 15 minutes. If you did not request it, you can ignore this email.</p>
                        <p style="margin:24px 0 0"><a href="%s" style="color:#ffffff">Open verification page</a></p>
                        """.formatted(code, HtmlUtils.htmlEscape(verificationUrl)), null),
                """
                Your levddit verification code is %s.

                Enter this code to verify your email address. It expires in 15 minutes.
                If you did not request it, you can ignore this email.

                Open the verification page: %s
                """.formatted(code, verificationUrl));
    }

    /** No button: a banned user can't sign in, so a link to the site would only lead to a failed login. */
    public Email ban(String username, String reason) {
        String name = HtmlUtils.htmlEscape(username);
        String why = HtmlUtils.htmlEscape(reason);
        return new Email(
                "Your levddit account has been suspended",
                layout("Your account has been suspended", """
                        <p style="margin:0 0 16px">Hi %s, a moderator has suspended your levddit account.
                        You can no longer sign in.</p>
                        <p style="margin:0 0 8px;color:#c7d0f3">Reason given by the moderator:</p>
                        <p style="margin:0 0 16px;padding:12px 16px;background:#293979;border-radius:8px">%s</p>
                        """.formatted(name, why), null),
                """
                Hi %s,

                A moderator has suspended your levddit account. You can no longer sign in.

                Reason given by the moderator:
                %s
                """.formatted(username, reason));
    }

    // The shared frame: logo, heading, body, an optional button to the site, footer. A literal % is written %%,
    // because .formatted() reads every single % as a placeholder.
    private String layout(String heading, String bodyHtml, String buttonLabel) {
        String button = buttonLabel == null ? "" : """
                <p style="margin:24px 0 0"><a href="%s" style="display:inline-block;padding:12px 24px;background:#ffffff;
                color:#1b2863;border-radius:8px;font-weight:600;text-decoration:none">%s</a></p>
                """.formatted(publicUrl, buttonLabel);
        return """
                <!doctype html>
                <html><body style="margin:0;padding:0;background:#1b2863">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#1b2863">
                  <tr><td align="center" style="padding:32px 16px">
                    <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"
                           style="max-width:560px;background:#354689;border-radius:12px;color:#d5d9e5;
                                  font-family:'Albert Sans',Arial,sans-serif;font-size:16px;line-height:1.5">
                      <tr><td style="padding:32px">
                        <img src="%s/brand/levi9-mark.png" width="48" height="48" alt="Levi9" style="display:block">
                        <h1 style="margin:24px 0 16px;font-size:22px;color:#ffffff">%s</h1>
                        %s
                        %s
                      </td></tr>
                    </table>
                    <p style="margin:16px 0 0;color:#c7d0f3;font-family:Arial,sans-serif;font-size:12px">
                      levddit, a Levi9 internship project. This is an automatic message.</p>
                  </td></tr>
                </table>
                </body></html>
                """.formatted(publicUrl, heading, bodyHtml, button);
    }
}
