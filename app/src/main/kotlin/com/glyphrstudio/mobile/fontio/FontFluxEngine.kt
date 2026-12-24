package com.glyphrstudio.mobile.fontio

import android.content.Context
import android.util.Base64
import androidx.concurrent.futures.await
import androidx.javascriptengine.JavaScriptSandbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.system.measureTimeMillis

@Serializable
data class FontCompileResult(
    val ok: Boolean,
    val format: String = "",
    val byteLength: Int = 0,
    val magicHex: String = "",
    val base64: String = "",
    val error: String = "",
    val elapsedMs: Long = 0L,
    val runtime: String = "JavaScriptEngine"
)

/**
 * Headless on-demand font-flux-js compiler backed by Android's built-in V8 isolate
 * (androidx.javascriptengine). Instantiated only during import/export and closed
 * immediately afterward so V8 holds 0 MB RAM while editing.
 */
object FontFluxEngine {

    private val json = Json { ignoreUnknownKeys = true }

    private const val POLYFILLS_JS = """
        if (typeof globalThis.window === 'undefined') { globalThis.window = globalThis; }
        if (typeof globalThis.console === 'undefined') {
            globalThis.console = { log: function(){}, warn: function(){}, error: function(){}, info: function(){} };
        }
        if (typeof globalThis.TextEncoder === 'undefined') {
            globalThis.TextEncoder = class TextEncoder {
                encode(str) {
                    const out = [];
                    const s = String(str ?? '');
                    for (let i = 0; i < s.length; i++) {
                        let c = s.charCodeAt(i);
                        if (c < 0x80) {
                            out.push(c);
                        } else if (c < 0x800) {
                            out.push(0xc0 | (c >> 6), 0x80 | (c & 0x3f));
                        } else if (c >= 0xd800 && c <= 0xdbff && i + 1 < s.length) {
                            const c2 = s.charCodeAt(++i);
                            const cp = 0x10000 + (((c & 0x3ff) << 10) | (c2 & 0x3ff));
                            out.push(0xf0 | (cp >> 18), 0x80 | ((cp >> 12) & 0x3f), 0x80 | ((cp >> 6) & 0x3f), 0x80 | (cp & 0x3f));
                        } else {
                            out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f));
                        }
                    }
                    return new Uint8Array(out);
                }
            };
        }
        if (typeof globalThis.TextDecoder === 'undefined') {
            globalThis.TextDecoder = class TextDecoder {
                decode(input) {
                    if (!input) return '';
                    const bytes = input instanceof Uint8Array ? input : new Uint8Array(input.buffer || input);
                    let out = '';
                    for (let i = 0; i < bytes.length;) {
                        const b = bytes[i++];
                        if (b < 0x80) {
                            out += String.fromCharCode(b);
                        } else if (b < 0xe0) {
                            const b2 = bytes[i++] & 0x3f;
                            out += String.fromCharCode(((b & 0x1f) << 6) | b2);
                        } else if (b < 0xf0) {
                            const b2 = bytes[i++] & 0x3f;
                            const b3 = bytes[i++] & 0x3f;
                            out += String.fromCharCode(((b & 0x0f) << 12) | (b2 << 6) | b3);
                        } else {
                            const b2 = bytes[i++] & 0x3f;
                            const b3 = bytes[i++] & 0x3f;
                            const b4 = bytes[i++] & 0x3f;
                            const cp = ((b & 0x07) << 18) | (b2 << 12) | (b3 << 6) | b4;
                            out += String.fromCodePoint(cp);
                        }
                    }
                    return out;
                }
            };
        }
        if (typeof globalThis.structuredClone === 'undefined') {
            globalThis.structuredClone = function(value, seen) {
                if (value === null || typeof value !== 'object') return value;
                if (!seen) seen = new WeakMap();
                if (seen.has(value)) return seen.get(value);
                if (value instanceof Date) return new Date(value.getTime());
                if (value instanceof RegExp) return new RegExp(value.source, value.flags);
                if (value instanceof ArrayBuffer) return value.slice(0);
                if (ArrayBuffer.isView(value)) {
                    if (value instanceof DataView) {
                        return new DataView(value.buffer.slice(value.byteOffset, value.byteOffset + value.byteLength));
                    }
                    return new value.constructor(value);
                }
                if (value instanceof Map) {
                    const m = new Map();
                    seen.set(value, m);
                    value.forEach((v, k) => m.set(globalThis.structuredClone(k, seen), globalThis.structuredClone(v, seen)));
                    return m;
                }
                if (value instanceof Set) {
                    const s = new Set();
                    seen.set(value, s);
                    value.forEach(v => s.add(globalThis.structuredClone(v, seen)));
                    return s;
                }
                if (Array.isArray(value)) {
                    const arr = new Array(value.length);
                    seen.set(value, arr);
                    for (let i = 0; i < value.length; i++) {
                        arr[i] = globalThis.structuredClone(value[i], seen);
                    }
                    return arr;
                }
                const out = {};
                seen.set(value, out);
                const keys = Object.keys(value);
                for (let i = 0; i < keys.length; i++) {
                    const k = keys[i];
                    out[k] = globalThis.structuredClone(value[k], seen);
                }
                return out;
            };
        }
        globalThis.__gmToBase64 = function(arrayBuffer) {
            const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
            const bytes = new Uint8Array(arrayBuffer);
            let res = '';
            for (let i = 0; i < bytes.length; i += 3) {
                const a = bytes[i];
                const b = i + 1 < bytes.length ? bytes[i + 1] : 0;
                const c = i + 2 < bytes.length ? bytes[i + 2] : 0;
                const triple = (a << 16) | (b << 8) | c;
                res += chars[(triple >> 18) & 63];
                res += chars[(triple >> 12) & 63];
                res += i + 1 < bytes.length ? chars[(triple >> 6) & 63] : '=';
                res += i + 2 < bytes.length ? chars[triple & 63] : '=';
            }
            return res;
        };
    """

    /**
     * Compiles a FontFlux JSON spec into a font binary (.ttf / .otf / .sfnt).
     */
    suspend fun compileFontJson(
        context: Context,
        specJson: String,
        format: String = "ttf"
    ): FontCompileResult = withContext(Dispatchers.IO) {
        if (!JavaScriptSandbox.isSupported()) {
            return@withContext FontCompileResult(
                ok = false,
                error = "JavaScriptSandbox not supported on this device (WebView fallback needed)."
            )
        }

        var sandbox: JavaScriptSandbox? = null
        var rawResult = ""
        val elapsed = try {
            measureTimeMillis {
                val bundleJs = context.assets.open("font-flux-js.js").bufferedReader().use { it.readText() }
                sandbox = JavaScriptSandbox.createConnectedInstanceAsync(context).await()
                val isolate = sandbox!!.createIsolate()
                try {
                    isolate.evaluateJavaScriptAsync(POLYFILLS_JS).await()
                    isolate.evaluateJavaScriptAsync(bundleJs).await()
                    val escapedSpec = jsonStringLiteral(specJson)
                    val escapedFmt = jsonStringLiteral(format)
                    val compileScript = """
                        (function() {
                            try {
                                const spec = JSON.parse($escapedSpec);
                                const font = globalThis.FontFlux.create({
                                    family: spec.family || 'GlyphrMobile',
                                    unitsPerEm: spec.unitsPerEm || 1000,
                                    ascender: spec.ascender || 800,
                                    descender: spec.descender || -200
                                });
                                if (spec.styleName) font.info.styleName = spec.styleName;
                                (spec.glyphs || []).forEach(g => font.addGlyph(g));
                                (spec.substitutions || []).forEach(s => font.addSubstitution(s));
                                (spec.kerning || []).forEach(k => font.addKerning(k));
                                const buf = font.export({ format: $escapedFmt });
                                const bytes = new Uint8Array(buf);
                                const magic = Array.from(bytes.slice(0, 4)).map(b => b.toString(16).padStart(2, '0')).join('');
                                return JSON.stringify({
                                    ok: true,
                                    format: $escapedFmt,
                                    byteLength: bytes.length,
                                    magicHex: magic,
                                    base64: globalThis.__gmToBase64(buf)
                                });
                            } catch (e) {
                                return JSON.stringify({ ok: false, error: String(e && e.stack ? e.stack : e) });
                            }
                        })();
                    """.trimIndent()
                    rawResult = isolate.evaluateJavaScriptAsync(compileScript).await()
                } finally {
                    isolate.close()
                }
            }
        } catch (t: Throwable) {
            return@withContext FontCompileResult(
                ok = false,
                error = "${t::class.simpleName}: ${t.message}"
            )
        } finally {
            sandbox?.close()
        }

        return@withContext try {
            json.decodeFromString<FontCompileResult>(rawResult).copy(elapsedMs = elapsed)
        } catch (t: Throwable) {
            FontCompileResult(ok = false, error = "Bad isolate JSON: ${rawResult.take(240)} (${t.message})")
        }
    }

    /**
     * Parses a binary font (.ttf / .otf / .woff) inside an ephemeral V8 isolate and extracts
     * a normalized JSON snapshot consumed by [com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter].
     */
    suspend fun importFontBytes(
        context: Context,
        fontBytes: ByteArray
    ): FontCompileResult = withContext(Dispatchers.IO) {
        if (!JavaScriptSandbox.isSupported()) {
            return@withContext FontCompileResult(
                ok = false,
                error = "JavaScriptSandbox not supported on this device."
            )
        }
        var sandbox: JavaScriptSandbox? = null
        var rawResult = ""
        val elapsed = try {
            measureTimeMillis {
                val bundleJs = context.assets.open("font-flux-js.js").bufferedReader().use { it.readText() }
                val b64 = Base64.encodeToString(fontBytes, Base64.NO_WRAP)
                sandbox = JavaScriptSandbox.createConnectedInstanceAsync(context).await()
                val isolate = sandbox!!.createIsolate()
                try {
                    isolate.evaluateJavaScriptAsync(POLYFILLS_JS).await()
                    isolate.evaluateJavaScriptAsync(bundleJs).await()
                    val importScript = """
                        (function() {
                            try {
                                const b64 = ${jsonStringLiteral(b64)};
                                const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
                                const lut = new Uint8Array(256);
                                for (let i = 0; i < chars.length; i++) lut[chars.charCodeAt(i)] = i;
                                let len = Math.floor(b64.length * 0.75);
                                if (b64.endsWith('==')) len -= 2;
                                else if (b64.endsWith('=')) len -= 1;
                                const out = new Uint8Array(len);
                                let p = 0;
                                for (let i = 0; i < b64.length; i += 4) {
                                    const a = lut[b64.charCodeAt(i)];
                                    const b = lut[b64.charCodeAt(i + 1)];
                                    const c = lut[b64.charCodeAt(i + 2)];
                                    const d = lut[b64.charCodeAt(i + 3)];
                                    out[p++] = (a << 2) | (b >> 4);
                                    if (p < len) out[p++] = ((b & 15) << 4) | (c >> 2);
                                    if (p < len) out[p++] = ((c & 3) << 6) | (d & 63);
                                }
                                const font = globalThis.FontFlux.open(out);
                                const info = font.info || {};
                                const rawGlyphs = font.glyphs || font._data?.glyphs || [];
                                const glyphs = rawGlyphs.map(g => {
                                    let contours = [];
                                    try {
                                        contours = font.getGlyphContours(g.name) || g.contours || [];
                                    } catch (_) {
                                        contours = g.contours || [];
                                    }
                                    return {
                                        name: g.name || '',
                                        unicode: (g.unicode !== undefined && g.unicode !== null)
                                            ? g.unicode
                                            : (Array.isArray(g.unicodes) && g.unicodes.length > 0 ? g.unicodes[0] : null),
                                        advanceWidth: g.advanceWidth || 0,
                                        contours: contours
                                    };
                                });
                                const kerning = (typeof font.listKerning === 'function' ? font.listKerning() : []) || [];
                                const kerningClasses = (font._data && Array.isArray(font._data.kerningClasses)) ? font._data.kerningClasses : [];
                                const substitutions = (typeof font.listSubstitutions === 'function' ? font.listSubstitutions() : (font._data && font._data.substitutions) || []) || [];
                                const payload = {
                                    family: info.family || info.fontFamily || 'Imported Font',
                                    styleName: info.styleName || info.subfamily || 'Regular',
                                    unitsPerEm: info.unitsPerEm || 1000,
                                    ascender: info.ascender || 800,
                                    descender: info.descender || -200,
                                    capHeight: info.capHeight || null,
                                    xHeight: info.xHeight || null,
                                    glyphs: glyphs,
                                    kerning: kerning.slice(0, 8000),
                                    kerningClasses: kerningClasses.slice(0, 32),
                                    substitutions: substitutions.slice(0, 2000)
                                };
                                return JSON.stringify({ ok: true, base64: '', format: JSON.stringify(payload) });
                            } catch (e) {
                                return JSON.stringify({ ok: false, error: String(e && e.stack ? e.stack : e) });
                            }
                        })();
                    """.trimIndent()
                    rawResult = isolate.evaluateJavaScriptAsync(importScript).await()
                } finally {
                    isolate.close()
                }
            }
        } catch (t: Throwable) {
            return@withContext FontCompileResult(ok = false, error = "${t::class.simpleName}: ${t.message}")
        } finally {
            sandbox?.close()
        }
        return@withContext try {
            json.decodeFromString<FontCompileResult>(rawResult).copy(elapsedMs = elapsed)
        } catch (t: Throwable) {
            FontCompileResult(ok = false, error = "Bad import JSON: ${rawResult.take(240)} (${t.message})")
        }
    }

    /**
     * Milestone 0 spike test: compiles a minimal 2-glyph font (.notdef + 'A').
     */
    suspend fun runTwoGlyphSpike(context: Context): FontCompileResult {
        val spec = """
            {
              "family": "GlyphrSpike",
              "styleName": "Regular",
              "unitsPerEm": 1000,
              "ascender": 800,
              "descender": -200,
              "glyphs": [
                {
                  "name": ".notdef",
                  "unicode": 0,
                  "advanceWidth": 500,
                  "contours": [[
                    {"type":"M","x":50,"y":0},
                    {"type":"L","x":450,"y":0},
                    {"type":"L","x":450,"y":700},
                    {"type":"L","x":50,"y":700},
                    {"type":"L","x":50,"y":0}
                  ]]
                },
                {
                  "name": "uni0041",
                  "unicode": 65,
                  "advanceWidth": 600,
                  "contours": [[
                    {"type":"M","x":50,"y":0},
                    {"type":"L","x":300,"y":700},
                    {"type":"L","x":550,"y":0},
                    {"type":"L","x":450,"y":0},
                    {"type":"L","x":300,"y":450},
                    {"type":"L","x":150,"y":0},
                    {"type":"L","x":50,"y":0}
                  ]]
                }
              ]
            }
        """.trimIndent()
        return compileFontJson(context, spec, format = "ttf")
    }

    fun decodeBytes(result: FontCompileResult): ByteArray =
        if (result.base64.isNotEmpty()) Base64.decode(result.base64, Base64.DEFAULT) else ByteArray(0)

    private fun jsonStringLiteral(value: String): String =
        buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }
}
