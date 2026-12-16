package dev.herbert.ownclip.core

import dev.herbert.ownclip.data.LinkParseResult
import dev.herbert.ownclip.data.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkParserTest {

    @Test
    fun acceptsPlainYoutubeShortLink() {
        assertEquals(
            LinkParseResult.Valid("https://youtu.be/abc", Platform.YOUTUBE),
            ShareLinkParser.parse("https://youtu.be/abc"),
        )
    }

    @Test
    fun extractsLinkFromSentenceAndStripsTrailingPunctuation() {
        assertEquals(
            LinkParseResult.Valid("https://www.youtube.com/watch?v=abc&t=1", Platform.YOUTUBE),
            ShareLinkParser.parse("Look at this https://www.youtube.com/watch?v=abc&t=1."),
        )
    }

    @Test
    fun firstLinkWins() {
        val result = ShareLinkParser.parse(
            "https://vm.tiktok.com/AAA/ and https://youtu.be/bbb",
        )
        assertEquals(LinkParseResult.Valid("https://vm.tiktok.com/AAA/", Platform.TIKTOK), result)
    }

    @Test
    fun rejectsPlainHttp() {
        assertEquals(LinkParseResult.NotHttps, ShareLinkParser.parse("http://youtu.be/abc"))
    }

    @Test
    fun reportsNoLink() {
        assertEquals(LinkParseResult.NoLink, ShareLinkParser.parse(""))
        assertEquals(LinkParseResult.NoLink, ShareLinkParser.parse("hello"))
        assertEquals(LinkParseResult.NoLink, ShareLinkParser.parse("youtu.be/abc"))
    }

    @Test
    fun acceptsUppercaseSchemeAndHost() {
        assertEquals(
            LinkParseResult.Valid("HTTPS://YOUTU.BE/abc", Platform.YOUTUBE),
            ShareLinkParser.parse("HTTPS://YOUTU.BE/abc"),
        )
    }

    @Test
    fun recognisesTiktokShortHost() {
        assertEquals(
            LinkParseResult.Valid("https://vm.tiktok.com/ZMabc/", Platform.TIKTOK),
            ShareLinkParser.parse("https://vm.tiktok.com/ZMabc/"),
        )
    }

    @Test
    fun recognisesInstagramReel() {
        assertEquals(
            LinkParseResult.Valid(
                "https://www.instagram.com/reel/abc/?igsh=x",
                Platform.INSTAGRAM,
            ),
            ShareLinkParser.parse("https://www.instagram.com/reel/abc/?igsh=x"),
        )
    }

    @Test
    fun otherHostsAreOther() {
        assertEquals(
            LinkParseResult.Valid("https://vimeo.com/1", Platform.OTHER),
            ShareLinkParser.parse("https://vimeo.com/1"),
        )
    }

    @Test
    fun lookalikeDomainsAreNotMatched() {
        assertEquals(Platform.OTHER, ShareLinkParser.platformFor("notyoutube.com"))
        assertEquals(Platform.OTHER, ShareLinkParser.platformFor("youtube.com.evil.example"))
    }

    @Test
    fun platformForHandlesSubdomains() {
        assertEquals(Platform.YOUTUBE, ShareLinkParser.platformFor("www.youtube.com"))
        assertEquals(Platform.INSTAGRAM, ShareLinkParser.platformFor("m.instagram.com"))
    }

    @Test
    fun trailingPunctuationVariantsAreStripped() {
        val result = ShareLinkParser.parse("(https://youtu.be/abc)")
        assertEquals(LinkParseResult.Valid("https://youtu.be/abc", Platform.YOUTUBE), result)
        assertTrue(result is LinkParseResult.Valid)
    }
}
