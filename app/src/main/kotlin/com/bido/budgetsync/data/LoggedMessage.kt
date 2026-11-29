package com.bido.budgetsync.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One bank SMS or Telda notification the app read, kept for the training log: the text, what the parser made of it and why,
 * and, once reviewed, what was actually saved. Only messages from the ticked senders and Telda are kept; OTP codes are masked.
 */
@Entity(tableName = "message_log", indices = [Index("pendingKey")])
data class LoggedMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,              // SMS or TELDA
    val sender: String,              // SMS sender, or the notifying app's package
    val receivedAt: Long,
    val bodyHash: Int,
    val text: String,
    val channel: String = "",        // notification channel, for Telda
    val reason: String,              // SmsParser.Reason
    val amount: Double? = null,
    val merchant: String = "",
    val incoming: Boolean = false,
    val ipn: Boolean = false,
    val pendingKey: String = "",     // the item it became in To review, if any
    val outcome: String = "",        // CONFIRMED or DISMISSED once reviewed
    val finalAmount: Double? = null,
    val finalDescription: String = "",
    val finalCategory: String = "",
)
