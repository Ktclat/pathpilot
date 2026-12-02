package dev.pathpilot.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class UpstreamProblem(
    val code: String,
    val message: String,
    val parameter: String? = null,
) {
    companion object {
        private const val MAX_ERROR_BYTES = 64L * 1024
        private val requestIdPattern = Regex(
            "(?:req_[A-Za-z0-9]{1,64}|[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})"
        )
        private val unsupportedDetail = Regex(
            """Unsupported parameter: ['"]?([a-z_]+)['"]?\.?""", RegexOption.IGNORE_CASE,
        )
        private val publicParameters = setOf(
            "model", "input", "messages", "instructions", "tools", "tool_choice", "parallel_tool_calls",
            "reasoning", "reasoning_effort", "include", "text", "stream", "stream_options", "store",
            "previous_response_id", "background", "prompt_cache_options", "prompt_cache_key",
            "max_output_tokens", "max_completion_tokens", "max_tokens", "temperature", "top_p",
            "service_tier", "metadata", "response_format", "stop", "n",
        )

        fun requestId(response: Response): String? =
            response.header("X-Request-Id")?.takeIf(requestIdPattern::matches)

        fun from(response: Response): UpstreamProblem {
            if (response.code in setOf(400, 422)) parameterProblem(response)?.let { return it }
            val message = when (response.code) {
                400, 422 -> "The provider rejected the request. Check the model and request parameters."
                401, 403 -> "The provider denied access. Check the account and model permissions."
                429 -> "The provider rate limit was reached."
                else -> "The provider returned HTTP ${response.code}."
            }
            return UpstreamProblem("upstream_error", message)
        }

        private fun parameterProblem(response: Response): UpstreamProblem? {
            val error = readObject(response) ?: return null
            val fields = error["error"] as? JsonObject ?: error
            val detail = (error["detail"] ?: fields["message"]).stringValue()
            val namedInDetail = detail?.let(unsupportedDetail::matchEntire)?.groupValues?.get(1)
            val parameter = fields["param"].stringValue() ?: namedInDetail
            if (parameter == null || parameter !in publicParameters) return null
            return when (fields["code"].stringValue() ?: fields["type"].stringValue()) {
                "unsupported_parameter" -> UpstreamProblem("unsupported_parameter", "The provider does not support '$parameter'.", parameter)
                "missing_required_parameter" -> UpstreamProblem("missing_required_parameter", "The provider requires '$parameter'.", parameter)
                "invalid_value", "invalid_type", "invalid_parameter" ->
                    UpstreamProblem("invalid_parameter", "The provider rejected the value of '$parameter'.", parameter)
                else -> if (namedInDetail == parameter) UpstreamProblem(
                    "unsupported_parameter", "The provider does not support '$parameter'.", parameter,
                ) else null
            }
        }

        private fun readObject(response: Response): JsonObject? {
            val source = response.body?.source() ?: return null
            return try {
                source.timeout().deadline(1, TimeUnit.SECONDS)
                if (source.request(MAX_ERROR_BYTES + 1)) null
                else Json.parseToJsonElement(source.readUtf8()) as? JsonObject
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun JsonElement?.stringValue(): String? =
            (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
