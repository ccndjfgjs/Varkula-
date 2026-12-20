package com.varkula.app.net

import com.varkula.app.model.Attachment
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageLimitTest {

    @Test
    fun keepsOnlyLatestImages_andSkipsNonImages() {
        val msgs = (1..10).map { i ->
            ChatMessage(role = Role.USER, text = "м$i", attachments = listOf(Attachment("img$i.jpg", "image/jpeg"), Attachment("doc$i.txt", "text/plain")))
        }
        val sent = imagesToSend(msgs)
        assertEquals(MAX_IMAGES_PER_REQUEST, sent.size)
        assertEquals((5..10).map { "img$it.jpg" }.toSet(), sent)
    }

    @Test
    fun emptyHistoryHasNoImages() {
        assertEquals(emptySet<String>(), imagesToSend(emptyList()))
    }
}
