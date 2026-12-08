package com.gmp.offline.data.remote.dto

import com.google.gson.annotations.SerializedName

// Espejo de GET/PUT /quotes (ver quotesController.js en el backend).
data class RemoteQuoteDto(
    val uuid: String,
    val title: String? = null,
    @SerializedName("client_name") val clientName: String? = null,
    @SerializedName("client_ci") val clientCi: String? = null,
    @SerializedName("client_phone") val clientPhone: String? = null,
    val address: String? = null,
    val notes: String? = null,
    val status: String? = null,
    val items: List<RemoteQuoteItemDto>? = null,
    @SerializedName("created_by_uuid") val createdByUuid: String? = null,
    @SerializedName("created_by_name") val createdByName: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
)

data class RemoteQuoteItemDto(
    val uuid: String,
    @SerializedName("material_uuid") val materialUuid: String?,
    val description: String,
    val unit: String?,
    val quantity: String,
    @SerializedName("unit_price") val unitPrice: String,
    val position: Int,
)

data class UpsertQuoteRequest(
    val title: String,
    @SerializedName("client_name") val clientName: String,
    @SerializedName("client_ci") val clientCi: String?,
    @SerializedName("client_phone") val clientPhone: String?,
    val address: String?,
    val notes: String,
    val status: String,
    val items: List<RemoteQuoteItemDto>,
)

// Espejo de GET/PUT /quote-templates (ver quoteTemplatesController.js).
data class RemoteQuoteTemplateDto(
    val uuid: String,
    val name: String? = null,
    val items: List<RemoteQuoteItemDto>? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
)

data class UpsertQuoteTemplateRequest(
    val name: String,
    val items: List<RemoteQuoteItemDto>,
)
