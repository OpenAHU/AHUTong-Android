package com.ahu.ahutong.data.express

import kotlinx.serialization.Serializable

/** 一条取件码：来自一条取件短信；同一短信的多个取件码各成一条。 */
@Serializable
data class ExpressPickup(
    val id: String,
    val code: String,
    val station: String,
    val carrier: String,
    val sender: String,
    val receivedAt: Long,
    val body: String,
)
