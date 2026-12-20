package dev.herbert.ownclip.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareIntentTest {

    private val send = "android.intent.action.SEND"

    @Test
    fun acceptsPlainTextSend() {
        assertEquals(
            "https://youtu.be/abc",
            ShareIntent.extractText(send, "text/plain", "https://youtu.be/abc", null),
        )
        assertEquals(
            "https://youtu.be/abc",
            ShareIntent.extractText(send, "text/plain", null, "https://youtu.be/abc"),
        )
    }

    @Test
    fun rejectsHtmlAndWildcardTypes() {
        assertNull(ShareIntent.extractText(send, "text/html", "https://youtu.be/abc", null))
        assertNull(ShareIntent.extractText(send, "text/*", "https://youtu.be/abc", null))
        assertNull(ShareIntent.extractText(send, null, "https://youtu.be/abc", null))
    }

    @Test
    fun rejectsNonSendActions() {
        assertNull(ShareIntent.extractText("android.intent.action.VIEW", "text/plain", "https://youtu.be/abc", null))
        assertNull(ShareIntent.extractText(null, "text/plain", "https://youtu.be/abc", null))
    }

    @Test
    fun rejectsBlankText() {
        assertNull(ShareIntent.extractText(send, "text/plain", "", null))
        assertNull(ShareIntent.extractText(send, "text/plain", "   ", null))
        assertNull(ShareIntent.extractText(send, "text/plain", null, null))
    }
}
