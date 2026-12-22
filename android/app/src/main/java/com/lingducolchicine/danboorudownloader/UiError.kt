package com.lingducolchicine.danboorudownloader

import android.content.Context

internal fun localizedErrorMessage(context: Context, message: String): String = when {
    message == "Invalid Danbooru response" -> context.getString(R.string.invalid_danbooru_response)
    message == "Unexpected post ID" -> context.getString(R.string.unexpected_post_id)
    message == "Invalid account profile" -> context.getString(R.string.invalid_account_profile)
    message.equals("Timeout.", ignoreCase = true) ||
        message.equals("Timeout", ignoreCase = true) ||
        message.equals("Read timed out", ignoreCase = true) -> context.getString(R.string.request_timed_out)
    message.startsWith("Connection failed after trying alternate addresses: ") ->
        context.getString(R.string.connection_failed,
            localizedErrorMessage(context, message.substringAfter(": ")))
    else -> message
}
