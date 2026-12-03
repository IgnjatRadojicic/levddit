package com.levi9.reddit.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.levi9.reddit.notification.client.Email;
import org.junit.jupiter.api.Test;

/** The two emails' content, and that text from people (usernames, ban reasons) can never become markup. */
class EmailTemplatesTest {
    private final EmailTemplates templates = new EmailTemplates("https://levddit.example");

    @Test
    void theWelcomeEmailGreetsTheUserAndLinksToTheSite() {
        Email email = templates.welcome("marko");

        assertThat(email.subject()).isEqualTo("Welcome to Levddit, marko");
        assertThat(email.html()).contains("Welcome to Levddit, marko!")
                .contains("src=\"https://levddit.example/brand/levi9-mark.png\"")
                .contains("src=\"https://levddit.example/brand/levi9-logo-light.png\"")
                .contains("href=\"https://levddit.example\"");
        assertThat(email.text()).contains("Welcome to Levddit, marko!").contains("https://levddit.example");
    }

    @Test
    void theBanEmailGivesTheReasonAndHasNoLinkToTheSite() {
        Email email = templates.ban("marko", "Spam in three communities");

        assertThat(email.subject()).isEqualTo("Your Levddit account has been suspended");
        assertThat(email.html()).contains("Hi marko").contains("Spam in three communities").doesNotContain("<a ");
        assertThat(email.text()).contains("Spam in three communities");
    }

    @Test
    void verificationEmailIncludesTheCodeAndEncodedVerificationLink() {
        Email email = templates.verification("ana+test@example.test", "012345");

        assertThat(email.subject()).contains("verification code");
        assertThat(email.html()).contains("012345")
                .contains("href=\"https://levddit.example/signup?verify=1&amp;email=ana%2Btest%40example.test\"");
        assertThat(email.text()).contains("012345")
                .contains("https://levddit.example/signup?verify=1&email=ana%2Btest%40example.test");
    }

    @Test
    void aReasonWithMarkupIsShownAsTextNotAsALink() {
        Email email = templates.ban("marko", "<a href=\"http://evil.example\">click</a> & more");

        assertThat(email.html()).contains("&lt;a href=&quot;http://evil.example&quot;&gt;click&lt;/a&gt; &amp; more")
                .doesNotContain("<a href=\"http://evil.example\"");
        assertThat(email.text()).contains("<a href=\"http://evil.example\">click</a> & more"); // plain text: as written
    }

    @Test
    void aUsernameWithMarkupIsEscapedInTheHtml() {
        Email email = templates.welcome("<b>marko</b>");

        assertThat(email.html()).contains("Welcome to Levddit, &lt;b&gt;marko&lt;/b&gt;!").doesNotContain("<b>marko</b>");
    }
}
