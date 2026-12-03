package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.data.model.StudyVideo
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object IntentHelper {

    const val AVRENDRA_WHATSAPP_URL = "https://wa.me/919523166430"

    /**
     * Opens a direct WhatsApp chat with Avrendra using ACTION_VIEW.
     * Android automatically routes https://wa.me/... to WhatsApp if installed,
     * or falls back to the user's default web browser if WhatsApp is not installed.
     */
    fun openWhatsAppAvrendra(context: Context, prefilledMessage: String? = null) {
        val url = if (!prefilledMessage.isNullOrBlank()) {
            val encoded = URLEncoder.encode(prefilledMessage, StandardCharsets.UTF_8.name())
            "$AVRENDRA_WHATSAPP_URL?text=$encoded"
        } else {
            AVRENDRA_WHATSAPP_URL
        }

        val uri = Uri.parse(url)
        val primaryIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(primaryIntent)
        } catch (_: ActivityNotFoundException) {
            val browserFallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(browserFallback)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    context,
                    "No app found to open WhatsApp or web links.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun openAskAvrendraForVideo(context: Context, video: StudyVideo) {
        val safeUrl = if (Formatters.isValidVideoId(video.id)) {
            "https://youtu.be/${video.id}"
        } else {
            ""
        }
        val message = buildString {
            append("Hi Avrendra, I have a question about this StudyTube lecture: \"")
            append(video.title)
            append("\"")
            if (safeUrl.isNotEmpty()) {
                append(" ($safeUrl)")
            }
        }
        openWhatsAppAvrendra(context, message)
    }

    fun shareVideo(context: Context, video: StudyVideo) {
        if (!Formatters.isValidVideoId(video.id)) return
        val shareText = "${video.title}\nhttps://youtu.be/${video.id}"
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, video.title)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(sendIntent, "Share lecture via").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Unable to open share menu.", Toast.LENGTH_SHORT).show()
        }
    }

    fun openExternalUrl(context: Context, url: String) {
        val parsed = Uri.parse(url)
        if (parsed.scheme != "https" && parsed.scheme != "http") return
        val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No browser found to open link.", Toast.LENGTH_SHORT).show()
        }
    }
}
