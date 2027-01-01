package com.thornhill.dailey.sync

import com.thornhill.dailey.BuildConfig
import com.thornhill.dailey.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class ApiResult<T>(
    val ok: Boolean,
    val data: T? = null,
    val error: String? = null,
    val code: String? = null
)

class SupabaseClient(private val session: SessionStore, private val db: DaileyDb) {
    private val baseUrl: String = run {
        val raw = BuildConfig.SUPABASE_URL.trim()
        if (raw.isBlank()) ""
        else {
            val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
            runCatching {
                val u = URL(normalized)
                val port = if (u.port != -1) ":${u.port}" else ""
                "${u.protocol}://${u.host}$port"
            }.getOrElse { normalized.trimEnd('/') }
        }
    }
    private val apiKey = BuildConfig.SUPABASE_KEY

    private fun configured(): Boolean = baseUrl.isNotBlank() && apiKey.isNotBlank()

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
        prefer: String? = null
    ): Pair<Int, String> {
        val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Content-Type", "application/json")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            if (!prefer.isNullOrBlank()) setRequestProperty("Prefer", prefer)
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        return code to text
    }

    private fun parseErr(raw: String, fallback: String): String = runCatching {
        val j = JSONObject(raw)
        j.optString("msg").ifBlank {
            j.optString("error_description").ifBlank {
                j.optString("message").ifBlank { fallback }
            }
        }
    }.getOrDefault(fallback)

    private fun parseErrCode(raw: String): String = runCatching {
        JSONObject(raw).optString("error_code", "")
    }.getOrDefault("")

    private fun checkEmailExists(email: String): Boolean? = runCatching {
        val payload = JSONObject().put("p_email", email.trim().lowercase()).toString()
        val (code, text) = request("POST", "/rest/v1/rpc/dailey_email_exists", payload)
        if (code !in 200..299) null
        else when (text.trim().lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }.getOrNull()

    fun signIn(email: String, password: String): ApiResult<Unit> {
        if (!configured()) return ApiResult(false, error = "Supabase secrets are missing.")
        val cleanEmail = email.trim()
        return runCatching {
            val payload = JSONObject().put("email", cleanEmail).put("password", password).toString()
            val (code, text) = request("POST", "/auth/v1/token?grant_type=password", payload)
            if (code !in 200..299) {
                val errCode = parseErrCode(text)
                val msg = parseErr(text, "Sign in failed ($code)")
                if (errCode == "email_not_confirmed") {
                    return ApiResult(false, error = "Please verify your email first, then sign in.", code = "EMAIL_NOT_CONFIRMED")
                }
                if (errCode == "invalid_credentials" || msg.contains("invalid login credentials", ignoreCase = true)) {
                    return when (checkEmailExists(cleanEmail)) {
                        false -> ApiResult(
                            false,
                            error = "You are not registered yet. You don't have an account with $cleanEmail — please register below.",
                            code = "USER_NOT_FOUND"
                        )
                        true -> ApiResult(
                            false,
                            error = "Incorrect password for this account. Please try again.",
                            code = "WRONG_PASSWORD"
                        )
                        null -> ApiResult(
                            false,
                            error = "You don't have an account yet or the password is wrong. New user? Register below.",
                            code = "MAYBE_NEW_USER"
                        )
                    }
                }
                return ApiResult(false, error = msg)
            }
            val j = JSONObject(text)
            val user = j.getJSONObject("user")
            session.saveAuth(
                token = j.getString("access_token"),
                refresh = j.optString("refresh_token", ""),
                expiresIn = j.optLong("expires_in", 3600L),
                uid = user.getString("id"),
                userEmail = user.optString("email", cleanEmail)
            )
            ApiResult(true, Unit)
        }.getOrElse { ApiResult(false, error = it.message ?: "Network error") }
    }

    fun signUp(email: String, password: String): ApiResult<String> {
        if (!configured()) return ApiResult(false, error = "Supabase secrets are missing.")
        val cleanEmail = email.trim()
        return runCatching {
            val payload = JSONObject().put("email", cleanEmail).put("password", password).toString()
            val (code, text) = request("POST", "/auth/v1/signup", payload)
            if (code !in 200..299) {
                val errCode = parseErrCode(text)
                val msg = parseErr(text, "Sign up failed ($code)")
                if (errCode == "user_already_exists" || msg.contains("already registered", ignoreCase = true)) {
                    return ApiResult(
                        false,
                        error = "This email is already registered. Please sign in below.",
                        code = "USER_EXISTS"
                    )
                }
                return ApiResult(false, error = msg)
            }
            val j = JSONObject(text)
            val token = j.optString("access_token", "")
            if (token.isNotBlank()) {
                val user = j.getJSONObject("user")
                session.saveAuth(
                    token = token,
                    refresh = j.optString("refresh_token", ""),
                    expiresIn = j.optLong("expires_in", 3600L),
                    uid = user.getString("id"),
                    userEmail = user.optString("email", cleanEmail)
                )
                ApiResult(true, "SIGNED_IN")
            } else {
                ApiResult(true, "Account created. Check your email to confirm, then sign in.")
            }
        }.getOrElse { ApiResult(false, error = it.message ?: "Network error") }
    }

    private fun validToken(): ApiResult<String> {
        val tok = session.accessToken
        val nowSec = System.currentTimeMillis() / 1000L
        if (!tok.isNullOrBlank() && session.expiresAtSec - nowSec > 60L) {
            return ApiResult(true, tok)
        }
        val ref = session.refreshToken
        if (ref.isNullOrBlank()) return ApiResult(false, error = "Session expired. Please sign in again.")
        val payload = JSONObject().put("refresh_token", ref).toString()
        val (code, text) = request("POST", "/auth/v1/token?grant_type=refresh_token", payload)
        if (code !in 200..299) return ApiResult(false, error = parseErr(text, "Session expired. Please sign in again."))
        val j = JSONObject(text)
        val user = j.getJSONObject("user")
        val newTok = j.getString("access_token")
        session.saveAuth(
            token = newTok,
            refresh = j.optString("refresh_token", ref),
            expiresIn = j.optLong("expires_in", 3600L),
            uid = user.getString("id"),
            userEmail = user.optString("email", session.email ?: "")
        )
        return ApiResult(true, newTok)
    }

    fun seedAndSync(): ApiResult<String> {
        if (!configured()) return ApiResult(false, error = "Supabase secrets missing")
        return runCatching {
            val tokRes = validToken()
            if (!tokRes.ok) return ApiResult(false, error = tokRes.error)
            val tok = tokRes.data!!
            val uid = session.userId ?: return ApiResult(false, error = "No user id")

            if (session.seededUserId != uid) {
                val (sCode, sText) = request("POST", "/rest/v1/rpc/dailey_seed_defaults", "{}", tok)
                if (sCode !in 200..299) {
                    return ApiResult(false, error = parseErr(sText, "Default setup failed ($sCode)"))
                }
                session.seededUserId = uid
            }

            for (c in db.dirtyCurrencies()) {
                val j = JSONObject()
                    .put("user_id", uid)
                    .put("code", c.code)
                    .put("symbol", c.symbol)
                    .put("rate_to_base", c.rateToBase)
                    .put("is_base", c.isBase)
                    .put("updated_at", c.updatedAt)
                val (code, text) = request(
                    "POST", "/rest/v1/dailey_currencies?on_conflict=user_id,code",
                    j.toString(), tok, "resolution=merge-duplicates,return=minimal"
                )
                if (code in 200..299) db.markClean("currencies", "code", c.code)
                else return ApiResult(false, error = parseErr(text, "Currency sync error ($code)"))
            }

            for (a in db.dirtyAccounts()) {
                val j = JSONObject()
                    .put("id", a.id).put("user_id", uid).put("name", a.name)
                    .put("group_type", a.groupType).put("currency_code", a.currencyCode)
                    .put("opening_balance", a.openingBalance)
                    .put("card_limit", a.cardLimit ?: JSONObject.NULL)
                    .put("settlement_day", a.settlementDay ?: JSONObject.NULL)
                    .put("due_day", a.dueDay ?: JSONObject.NULL)
                    .put("is_included_in_total", a.isIncludedInTotal)
                    .put("is_deleted", a.isDeleted).put("updated_at", a.updatedAt)
                val (code, text) = request(
                    "POST", "/rest/v1/dailey_accounts?on_conflict=id",
                    j.toString(), tok, "resolution=merge-duplicates,return=minimal"
                )
                if (code in 200..299) db.markClean("accounts", "id", a.id)
                else return ApiResult(false, error = parseErr(text, "Account sync error ($code)"))
            }

            for (cat in db.dirtyCategories()) {
                val j = JSONObject()
                    .put("id", cat.id).put("user_id", uid).put("slug", cat.slug)
                    .put("parent_id", cat.parentId ?: JSONObject.NULL)
                    .put("type", cat.type).put("name", cat.name)
                    .put("icon_key", cat.iconKey).put("sort_order", cat.sortOrder)
                    .put("is_deleted", cat.isDeleted).put("updated_at", cat.updatedAt)
                val (code, text) = request(
                    "POST", "/rest/v1/dailey_categories?on_conflict=id",
                    j.toString(), tok, "resolution=merge-duplicates,return=minimal"
                )
                if (code in 200..299) db.markClean("categories", "id", cat.id)
                else return ApiResult(false, error = parseErr(text, "Category sync error ($code)"))
            }

            for (t in db.dirtyTransactions()) {
                val j = JSONObject()
                    .put("id", t.id).put("user_id", uid).put("tx_type", t.txType)
                    .put("account_id", t.accountId)
                    .put("to_account_id", t.toAccountId ?: JSONObject.NULL)
                    .put("category_id", t.categoryId ?: JSONObject.NULL)
                    .put("source_pool_id", t.sourcePoolId ?: JSONObject.NULL)
                    .put("amount", t.amount).put("currency_code", t.currencyCode)
                    .put("to_amount", t.toAmount ?: JSONObject.NULL)
                    .put("to_currency_code", t.toCurrencyCode ?: JSONObject.NULL)
                    .put("exchange_rate", t.exchangeRate)
                    .put("title", t.title ?: JSONObject.NULL)
                    .put("note", t.note ?: JSONObject.NULL)
                    .put("tx_at", t.txAt)
                    .put("receipt_uri", t.receiptUri ?: JSONObject.NULL)
                    .put("is_bookmark", t.isBookmark)
                    .put("is_deleted", t.isDeleted).put("updated_at", t.updatedAt)
                val (code, text) = request(
                    "POST", "/rest/v1/dailey_transactions?on_conflict=id",
                    j.toString(), tok, "resolution=merge-duplicates,return=minimal"
                )
                if (code in 200..299) db.markClean("transactions", "id", t.id)
                else return ApiResult(false, error = parseErr(text, "Transaction sync error ($code)"))
            }

            pullCurrencies(tok)?.let { return ApiResult(false, error = it) }
            pullAccounts(tok)?.let { return ApiResult(false, error = it) }
            pullCategories(tok)?.let { return ApiResult(false, error = it) }
            pullTransactions(tok)?.let { return ApiResult(false, error = it) }

            val stamp = fmtDateTime(Instant.now().toString())
            session.lastSyncAt = stamp
            ApiResult(true, stamp)
        }.getOrElse { ApiResult(false, error = it.message ?: "Offline · saved locally") }
    }

    private fun JSONObject.strOrNull(k: String): String? =
        if (isNull(k)) null else optString(k).takeIf { it.isNotEmpty() && it != "null" }

    private fun JSONObject.dblOrNull(k: String): Double? =
        if (isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }

    private fun JSONObject.intOrNull(k: String): Int? =
        if (isNull(k)) null else optInt(k)

    private fun pullCurrencies(tok: String): String? {
        val (code, text) = request("GET", "/rest/v1/dailey_currencies?select=*&order=code.asc", token = tok)
        if (code !in 200..299) return parseErr(text, "Failed loading currencies ($code)")
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val j = arr.getJSONObject(i)
            db.upsertCurrency(CurrencyItem(
                code = j.getString("code"),
                symbol = j.getString("symbol"),
                rateToBase = j.getDouble("rate_to_base"),
                isBase = j.getBoolean("is_base"),
                updatedAt = j.getString("updated_at")
            ), markDirty = false)
        }
        return null
    }

    private fun pullAccounts(tok: String): String? {
        val (code, text) = request("GET", "/rest/v1/dailey_accounts?select=*&order=name.asc", token = tok)
        if (code !in 200..299) return parseErr(text, "Failed loading accounts ($code)")
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val j = arr.getJSONObject(i)
            db.upsertAccount(AccountItem(
                id = j.getString("id"),
                name = j.getString("name"),
                groupType = j.getString("group_type"),
                currencyCode = j.getString("currency_code"),
                openingBalance = j.getDouble("opening_balance"),
                cardLimit = j.dblOrNull("card_limit"),
                settlementDay = j.intOrNull("settlement_day"),
                dueDay = j.intOrNull("due_day"),
                isIncludedInTotal = j.optBoolean("is_included_in_total", true),
                isDeleted = j.optBoolean("is_deleted", false),
                updatedAt = j.getString("updated_at")
            ), markDirty = false)
        }
        return null
    }

    private fun pullCategories(tok: String): String? {
        val (code, text) = request("GET", "/rest/v1/dailey_categories?select=*&order=sort_order.asc,name.asc", token = tok)
        if (code !in 200..299) return parseErr(text, "Failed loading categories ($code)")
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val j = arr.getJSONObject(i)
            db.upsertCategory(CategoryItem(
                id = j.getString("id"),
                slug = j.getString("slug"),
                parentId = j.strOrNull("parent_id"),
                type = j.getString("type"),
                name = j.getString("name"),
                iconKey = j.optString("icon_key", "tag"),
                sortOrder = j.optInt("sort_order", 0),
                isDeleted = j.optBoolean("is_deleted", false),
                updatedAt = j.getString("updated_at")
            ), markDirty = false)
        }
        return null
    }

    private fun pullTransactions(tok: String): String? {
        val (code, text) = request("GET", "/rest/v1/dailey_transactions?select=*&order=tx_at.desc", token = tok)
        if (code !in 200..299) return parseErr(text, "Failed loading transactions ($code)")
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val j = arr.getJSONObject(i)
            db.upsertTransaction(TransactionItem(
                id = j.getString("id"),
                txType = j.getString("tx_type"),
                accountId = j.getString("account_id"),
                toAccountId = j.strOrNull("to_account_id"),
                categoryId = j.strOrNull("category_id"),
                sourcePoolId = j.strOrNull("source_pool_id"),
                amount = j.getDouble("amount"),
                currencyCode = j.getString("currency_code"),
                toAmount = j.dblOrNull("to_amount"),
                toCurrencyCode = j.strOrNull("to_currency_code"),
                exchangeRate = j.optDouble("exchange_rate", 1.0),
                title = j.strOrNull("title"),
                note = j.strOrNull("note"),
                txAt = j.getString("tx_at"),
                receiptUri = j.strOrNull("receipt_uri"),
                isBookmark = j.optBoolean("is_bookmark", false),
                isDeleted = j.optBoolean("is_deleted", false),
                updatedAt = j.getString("updated_at")
            ), markDirty = false)
        }
        return null
    }

    fun checkAccountSetupState(): ApiResult<Boolean> {
        if (!configured()) return ApiResult(ok = false, error = "Supabase secrets missing")
        return runCatching {
            val tokRes = validToken()
            if (!tokRes.ok) return ApiResult(ok = false, error = tokRes.error)
            val tok = tokRes.data!!
            val uid = session.userId ?: return ApiResult(ok = false, error = "No user id")
            val (code, text) = request(
                "GET",
                "/rest/v1/dailey_accounts?select=id,currency_code&is_deleted=eq.false",
                token = tok
            )
            if (code !in 200..299) return ApiResult(ok = false, error = parseErr(text, "Setup check failed ($code)"))
            val arr = JSONArray(text)
            if (arr.length() == 0) return ApiResult(ok = true, data = false)
            val curs = linkedSetOf<String>()
            for (i in 0 until arr.length()) {
                val cc = arr.getJSONObject(i).optString("currency_code", "").trim()
                if (cc.isNotEmpty()) curs.add(cc)
            }
            val list = curs.toList()
            if (list.size == 1) {
                session.accountMode = "single"
                session.primaryCurrency = list[0]
                session.secondaryCurrency = null
                session.displayCurrency = list[0]
            } else if (list.size >= 2) {
                session.accountMode = "multi"
                val prim = if (session.displayCurrency in list) session.displayCurrency else list[0]
                session.primaryCurrency = prim
                session.secondaryCurrency = list.firstOrNull { it != prim }
                session.displayCurrency = prim
            }
            session.seededUserId = uid
            session.setupDoneUserId = uid
            ApiResult(ok = true, data = true)
        }.getOrElse { ApiResult(ok = false, error = it.message ?: "Offline · unable to verify setup") }
    }

    fun applyAccountSetup(
        mode: String,
        primaryCurrency: String,
        secondaryCurrency: String?,
        currencies: List<CurrencyItem>,
        newAccounts: List<AccountItem>,
        removeCurrencyCodes: List<String>,
        removeAccountIds: List<String>
    ): ApiResult<String> {
        if (!configured()) return ApiResult(ok = false, error = "Supabase secrets missing")
        return runCatching {
            val tokRes = validToken()
            if (!tokRes.ok) return ApiResult(ok = false, error = tokRes.error)
            val tok = tokRes.data!!
            val uid = session.userId ?: return ApiResult(ok = false, error = "No user id")

            // 1. Create chosen accounts FIRST so dailey_seed_defaults skips default SAR/INR accounts
            for (a in newAccounts) {
                val j = JSONObject()
                    .put("id", a.id).put("user_id", uid).put("name", a.name)
                    .put("group_type", a.groupType).put("currency_code", a.currencyCode)
                    .put("opening_balance", a.openingBalance)
                    .put("card_limit", a.cardLimit ?: JSONObject.NULL)
                    .put("settlement_day", a.settlementDay ?: JSONObject.NULL)
                    .put("due_day", a.dueDay ?: JSONObject.NULL)
                    .put("is_included_in_total", a.isIncludedInTotal)
                    .put("is_deleted", false).put("updated_at", a.updatedAt)
                val (code, text) = request(
                    "POST", "/rest/v1/dailey_accounts?on_conflict=id",
                    j.toString(), tok, "resolution=merge-duplicates,return=minimal"
                )
                if (code !in 200..299) return ApiResult(ok = false, error = parseErr(text, "Account setup error ($code)"))
                db.upsertAccount(a.copy(isDirty = false), markDirty = false)
            }

            // 2. Soft-delete unused empty accounts if switching mode
            for (aid in removeAccountIds) {
                val body = JSONObject().put("is_deleted", true).put("updated_at", nowIso()).toString()
                request("PATCH", "/rest/v1/dailey_accounts?id=eq.$aid&user_id=eq.$uid", body, tok, "return=minimal")
                db.loadAll().accounts.firstOrNull { it.id == aid }?.let {
                    db.upsertAccount(it.copy(isDeleted = true, updatedAt = nowIso(), isDirty = false), markDirty = false)
                }
            }

            // 3. Seed ALL categories, subcategories & income sources
            val (sCode, sText) = request("POST", "/rest/v1/rpc/dailey_seed_defaults", "{}", tok)
            if (sCode !in 200..299) return ApiResult(ok = false, error = parseErr(sText, "Category setup error ($sCode)"))

            // 4. Remove unwanted default currencies (e.g., SAR/USD in Single India mode)
            for (cc in removeCurrencyCodes) {
                if (cc.isNotEmpty() && cc.all { it.isLetter() }) {
                    request("DELETE", "/rest/v1/dailey_currencies?user_id=eq.$uid&code=eq.$cc", token = tok)
                    db.deleteCurrencyLocal(cc)
                }
            }

            // 5. Upsert chosen currencies with exact base & rate
            for (c in currencies) {
                val j = JSONObject()
                    .put("user_id", uid).put("code", c.code).put("symbol", c.symbol)
                    .put("rate_to_base", c.rateToBase).put("is_base", c.isBase)
                    .put("updated_at", c.updatedAt)
                val (code, text) = request(
                    "POST", "/rest/v1/dailey_currencies?on_conflict=user_id,code",
                    j.toString(), tok, "resolution=merge-duplicates,return=minimal"
                )
                if (code !in 200..299) return ApiResult(ok = false, error = parseErr(text, "Currency setup error ($code)"))
                db.upsertCurrency(c.copy(isDirty = false), markDirty = false)
            }

            session.accountMode = mode
            session.primaryCurrency = primaryCurrency
            session.secondaryCurrency = secondaryCurrency
            session.displayCurrency = primaryCurrency
            session.seededUserId = uid
            session.setupDoneUserId = uid
            seedAndSync()
        }.getOrElse { ApiResult(ok = false, error = it.message ?: "Setup failed · check connection") }
    }
}
