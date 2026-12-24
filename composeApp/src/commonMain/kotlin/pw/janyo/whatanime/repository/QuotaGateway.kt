package pw.janyo.whatanime.repository

import pw.janyo.whatanime.model.SearchQuota

fun interface QuotaGateway {
    suspend fun showQuota(apiKey: String): SearchQuota
}
