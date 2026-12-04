package com.samuschat.ui.home

import com.samuschat.data.model.DirectMessage

fun belongsToDirectConversation(message: DirectMessage, me: String, contact: String): Boolean =
    message.id > 0 && ((message.senderEmail == me && message.recipientEmail == contact) ||
        (message.senderEmail == contact && message.recipientEmail == me))

fun mergeDirectMessages(current: List<DirectMessage>, incoming: List<DirectMessage>): List<DirectMessage> {
    val result = current.associateBy { it.id }.toMutableMap()
    for (message in incoming) {
        val previous = result[message.id]
        if (previous?.editedAt == null || message.editedAt != null && message.editedAt >= previous.editedAt) result[message.id] = message
    }
    return result.values.sortedByDescending { it.id }
}
