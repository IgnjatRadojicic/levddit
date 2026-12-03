package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.client.Email;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import org.springframework.web.util.HtmlUtils;

/**
 * The verification, welcome and ban emails: subject, HTML body and a plain-text body. The HTML matches the welcome
 * page: white card, the Levi9 mark beside "Levddit", ink text, a brand-blue pill button and the brand-blue footer band
 * with the Levi9 logo. Built with tables and inline styles because email clients ignore most modern CSS; images are
 * hosted PNGs because Gmail shows neither SVG nor images embedded in the HTML. Every value that comes from a person (the
 * username, the ban reason) is HTML-escaped, so it can never add markup or links to an email sent from our address. The
 * subject and the text body are not HTML, so they use the values as written.
 */
@Component
public class EmailTemplates {
    // The welcome page's tokens (frontend: --ink, --muted, --accent, --surface, the footer band, --line on white).
    private static final String INK = "#141833";
    private static final String MUTED = "#62677b";
    private static final String ACCENT = "#2b3fa0";
    private static final String SURFACE = "#f1f3fa";
    private static final String BAND = "#22348f";
    private static final String LINE = "#e3e4e9";
    private static final String FONT = "'Albert Sans',system-ui,-apple-system,'Segoe UI',Arial,sans-serif";

    private final String publicUrl;

    EmailTemplates(@Value("${app.public-url}") String publicUrl) {
        this.publicUrl = publicUrl;
    }

    public Email welcome(String username) {
        String name = HtmlUtils.htmlEscape(username);
        return new Email(
                "Welcome to Levddit, " + username,
                layout("Welcome to Levddit", "Levddit &middot; join us from anywhere",
                        "Welcome to Levddit, %s!".formatted(name), """
                        <p style="margin:0">Your account is ready. Join a few communities, share a post and vote on
                        what you like: your feed fills up with what Levi9 people in every office are talking
                        about.</p>
                        """, "Open Levddit"),
                """
                Welcome to Levddit, %s!

                Your account is ready. Join a few communities, share a post and vote on what you like:
                your feed fills up with what Levi9 people in every office are talking about.

                Open Levddit: %s
                """.formatted(username, publicUrl));
    }

    public Email verification(String email, String code) {
        String verificationUrl = publicUrl + "/signup?verify=1&email="
                + URLEncoder.encode(email, StandardCharsets.UTF_8);
        return new Email(
                "Your Levddit verification code",
                layout("Verify your email address", "Levddit &middot; email verification",
                        "Verify your email address", """
                        <p style="margin:0 0 16px">Enter this code to verify your email address:</p>
                        <p style="margin:0 0 20px;padding:14px 16px;background:%s;border:1px solid %s;border-radius:12px;
                           font-size:30px;font-weight:700;letter-spacing:8px;line-height:1.2;color:%s">%s</p>
                        <p style="margin:0">The code expires in 15 minutes. If you did not request it, you can ignore
                        this email.</p>
                        <p style="margin:20px 0 0"><a href="%s" style="color:%s;font-weight:600">Open the verification
                        page &rsaquo;</a></p>
                        """.formatted(SURFACE, LINE, INK, code, HtmlUtils.htmlEscape(verificationUrl), ACCENT), null),
                """
                Your Levddit verification code is %s.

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
                "Your Levddit account has been suspended",
                layout("Your Levddit account has been suspended", "Levddit &middot; account notice",
                        "Your account has been suspended", """
                        <p style="margin:0 0 20px">Hi %s, a moderator has suspended your Levddit account.
                        You can no longer sign in.</p>
                        <p style="margin:0 0 8px;font-size:14px;color:%s">Reason given by the moderator</p>
                        <p style="margin:0;padding:14px 16px;background:%s;border:1px solid %s;border-radius:12px">%s</p>
                        """.formatted(name, MUTED, SURFACE, LINE, why), null),
                """
                Hi %s,

                A moderator has suspended your Levddit account. You can no longer sign in.

                Reason given by the moderator:
                %s
                """.formatted(username, reason));
    }

    // The shared frame: brand row, kicker, heading, body, an optional pill button to the site, the blue footer band.
    // A literal % is written %%, because .formatted() reads every single % as a placeholder.
    private String layout(String title, String kicker, String heading, String bodyHtml, String buttonLabel) {
        String button = buttonLabel == null ? "" : """
                <table role="presentation" cellpadding="0" cellspacing="0" style="margin:28px 0 0"><tr>
                  <td style="background:%s;border-radius:999px">
                    <a href="%s" style="display:inline-block;padding:14px 28px;color:#ffffff;font-family:%s;
                       font-size:16px;font-weight:600;line-height:1;text-decoration:none;border-radius:999px">%s &rsaquo;</a>
                  </td>
                </tr></table>
                """.formatted(ACCENT, publicUrl, FONT, buttonLabel);
        return """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <meta name="color-scheme" content="light only">
                <meta name="supported-color-schemes" content="light">
                <link href="https://fonts.googleapis.com/css2?family=Albert+Sans:wght@400;500;600&amp;display=swap" rel="stylesheet">
                <title>%1$s</title>
                </head>
                <body style="margin:0;padding:0;background:%2$s">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:%2$s">
                  <tr><td align="center" style="padding:32px 16px">
                    <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"
                           style="max-width:560px;background:#ffffff;border:1px solid %3$s;border-radius:16px;
                                  border-collapse:separate;overflow:hidden;color:%4$s;font-family:%5$s;
                                  font-size:17px;line-height:1.55">
                      <tr><td style="padding:28px 32px 0">
                        <table role="presentation" cellpadding="0" cellspacing="0"><tr>
                          <td style="vertical-align:middle">
                            <img src="%6$s/brand/levi9-mark.png" width="28" height="28" alt=""
                                 style="display:block;border:0;border-radius:4px"></td>
                          <td style="vertical-align:middle;padding-left:8px;font-family:%5$s;font-size:22px;
                                     font-weight:500;letter-spacing:-0.44px;line-height:1;color:%4$s">Levddit</td>
                        </tr></table>
                      </td></tr>
                      <tr><td style="padding:32px 32px 40px">
                        <p style="margin:0;font-size:14px;line-height:1.4;color:%7$s"><span style="display:inline-block;
                           width:8px;height:8px;border-radius:50%%;background:%8$s;vertical-align:middle;
                           margin-right:8px"></span>%9$s</p>
                        <h1 style="margin:16px 0 20px;font-family:%5$s;font-size:34px;line-height:1.12;font-weight:500;
                                   letter-spacing:-0.68px;color:%4$s">%10$s</h1>
                        %11$s
                        %12$s
                      </td></tr>
                      <tr><td style="padding:28px 32px;background:%13$s;color:#ffffff">
                        <img src="%6$s/brand/levi9-logo-light.png" width="90" height="45" alt="Levi9"
                             style="display:block;border:0">
                        <p style="margin:16px 0 0;font-size:14px;line-height:1.5;color:#ffffff">Levddit, the forum
                           for Levi9 people in all offices.</p>
                        <p style="margin:6px 0 0;font-size:12px;line-height:1.5;color:#c9cfe8">This is an automatic
                           message.</p>
                      </td></tr>
                    </table>
                  </td></tr>
                </table>
                </body>
                </html>
                """.formatted(title, SURFACE, LINE, INK, FONT, publicUrl, MUTED, ACCENT, kicker, heading,
                bodyHtml, button, BAND);
    }
}
