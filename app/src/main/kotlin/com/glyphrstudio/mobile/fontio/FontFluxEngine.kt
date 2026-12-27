package com.glyphrstudio.mobile.fontio

import android.content.Context
import android.util.Base64
import androidx.concurrent.futures.await
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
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
    val payload: String = "",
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
                constructor(encoding) {
                    const enc = String(encoding || 'utf-8').toLowerCase();
                    this._latin1 = (enc === 'latin1' || enc === 'iso-8859-1' || enc === 'windows-1252');
                }
                decode(input) {
                    if (!input) return '';
                    const bytes = input instanceof Uint8Array
                        ? input
                        : (ArrayBuffer.isView(input)
                            ? new Uint8Array(input.buffer, input.byteOffset, input.byteLength)
                            : new Uint8Array(input));
                    let out = '';
                    if (this._latin1) {
                        for (let i = 0; i < bytes.length; i++) out += String.fromCharCode(bytes[i]);
                        return out;
                    }
                    for (let i = 0; i < bytes.length;) {
                        const b = bytes[i++];
                        if (b < 0x80) {
                            out += String.fromCharCode(b);
                        } else if (b >= 0xc2 && b < 0xe0) {
                            if (i >= bytes.length) { out += '\uFFFD'; break; }
                            const b2 = bytes[i++];
                            if ((b2 & 0xc0) !== 0x80) { out += '\uFFFD'; i--; continue; }
                            out += String.fromCharCode(((b & 0x1f) << 6) | (b2 & 0x3f));
                        } else if (b >= 0xe0 && b < 0xf0) {
                            if (i + 1 >= bytes.length) { out += '\uFFFD'; break; }
                            const b2 = bytes[i++], b3 = bytes[i++];
                            if ((b2 & 0xc0) !== 0x80 || (b3 & 0xc0) !== 0x80) { out += '\uFFFD'; continue; }
                            out += String.fromCharCode(((b & 0x0f) << 12) | ((b2 & 0x3f) << 6) | (b3 & 0x3f));
                        } else if (b >= 0xf0 && b <= 0xf4) {
                            if (i + 2 >= bytes.length) { out += '\uFFFD'; break; }
                            const b2 = bytes[i++], b3 = bytes[i++], b4 = bytes[i++];
                            if ((b2 & 0xc0) !== 0x80 || (b3 & 0xc0) !== 0x80 || (b4 & 0xc0) !== 0x80) { out += '\uFFFD'; continue; }
                            const cp = ((b & 0x07) << 18) | ((b2 & 0x3f) << 12) | ((b3 & 0x3f) << 6) | (b4 & 0x3f);
                            out += (cp > 0x10FFFF) ? '\uFFFD' : String.fromCodePoint(cp);
                        } else {
                            out += '\uFFFD';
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
     * Compiles a FontFlux JSON spec into a font binary (.ttf / .otf / .woff / .sfnt).
     *
     * Key fixes:
     * - Clears FontFlux.create()'s default phantom `space` glyph so glyph IDs match
     *   OpenTypeCompiler 1-to-1 (preserving GDEF/GSUB/GPOS references).
     * - Pushes normalized glyphs directly into `font._data.glyphs` so `advanceWidth: 0`
     *   is never bypassed by FontFlux's falsy `t.advanceWidth &&` check in `addGlyph`.
     * - Injects binary-ready `GDEF`, `GSUB`, and `GPOS` tables via `font.setFeatures(...)`
     *   without triggering legacy kerning/substitution overwrites.
     */
    private const val MAX_HEAP_BYTES = 512L * 1024L * 1024L
    private const val MAX_RETURN_BYTES = 64 * 1024 * 1024
    private const val CHUNK_CHARS = 512 * 1024

    private fun createConfiguredIsolate(sandbox: JavaScriptSandbox): JavaScriptIsolate {
        val params = IsolateStartupParameters()
        if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
            params.maxHeapSizeBytes = MAX_HEAP_BYTES
        }
        if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT)) {
            params.maxEvaluationReturnSizeBytes = MAX_RETURN_BYTES
        }
        return sandbox.createIsolate(params)
    }

    private suspend fun loadBytesIntoIsolate(
        sandbox: JavaScriptSandbox,
        isolate: JavaScriptIsolate,
        name: String,
        bytes: ByteArray,
        jsVar: String
    ) {
        val canArrayBuf = sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_PROVIDE_CONSUME_ARRAY_BUFFER) &&
            sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_PROMISE_RETURN)
        if (canArrayBuf) {
            isolate.provideNamedData(name, bytes)
            val status = isolate.evaluateJavaScriptAsync(
                "(async () => { const ab = await android.consumeNamedDataAsArrayBuffer(${jsonStringLiteral(name)}); globalThis.$jsVar = new Uint8Array(ab); return 'OK'; })()"
            ).await()
            if (status == "OK") return
        }
        // Fallback: feed base64 in 256 KB chunks so V8 never parses a multi-MB JS string literal.
        isolate.evaluateJavaScriptAsync("globalThis.__gmB64Chunks = [];").await()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        var off = 0
        while (off < b64.length) {
            val end = (off + 262144).coerceAtMost(b64.length)
            isolate.evaluateJavaScriptAsync(
                "globalThis.__gmB64Chunks.push(${jsonStringLiteral(b64.substring(off, end))});"
            ).await()
            off = end
        }
        isolate.evaluateJavaScriptAsync(
            """
            (function() {
                const b64 = globalThis.__gmB64Chunks.join('');
                globalThis.__gmB64Chunks = null;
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
                globalThis.$jsVar = out;
                return 'OK';
            })();
            """.trimIndent()
        ).await()
    }

    private suspend fun readChunkedString(isolate: JavaScriptIsolate, jsVar: String, totalLen: Int): String {
        val sb = StringBuilder(totalLen.coerceAtMost(16 * 1024 * 1024))
        var offset = 0
        while (offset < totalLen) {
            val end = (offset + CHUNK_CHARS).coerceAtMost(totalLen)
            val chunk = isolate.evaluateJavaScriptAsync("globalThis.$jsVar.slice($offset, $end)").await()
            sb.append(chunk)
            offset = end
        }
        isolate.evaluateJavaScriptAsync("globalThis.$jsVar = null;").await()
        return sb.toString()
    }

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
                val isolate = createConfiguredIsolate(sandbox!!)
                try {
                    isolate.evaluateJavaScriptAsync(POLYFILLS_JS).await()
                    isolate.evaluateJavaScriptAsync(bundleJs).await()
                    loadBytesIntoIsolate(sandbox!!, isolate, "specBytes", specJson.toByteArray(Charsets.UTF_8), "__gmSpecBytes")
                    val normalizedFmt = if (format.equals("woff2", ignoreCase = true)) "ttf" else format.lowercase()
                    val escapedFmt = jsonStringLiteral(normalizedFmt)
                    val compileScript = """
                        (function() {
                            try {
                                const specText = new TextDecoder('utf-8').decode(globalThis.__gmSpecBytes);
                                globalThis.__gmSpecBytes = null;
                                const spec = JSON.parse(specText);
                                const family = spec.familyName || spec.family || 'GlyphrMobile';
                                const style = spec.styleName || 'Regular';
                                const upm = Number.isFinite(spec.unitsPerEm) ? spec.unitsPerEm : 1000;
                                const asc = Number.isFinite(spec.ascender) ? spec.ascender : Math.round(upm * 0.8);
                                const desc = Number.isFinite(spec.descender) ? spec.descender : -Math.round(upm * 0.2);

                                const font = globalThis.FontFlux.create({
                                    family: family,
                                    style: style,
                                    unitsPerEm: upm,
                                    ascender: asc,
                                    descender: desc
                                });
                                font.info.familyName = family;
                                font.info.styleName = style;
                                if (spec.postScriptName) font.info.postScriptName = spec.postScriptName;
                                if (Number.isFinite(spec.capHeight)) font.info.capHeight = spec.capHeight;
                                if (Number.isFinite(spec.xHeight)) font.info.xHeight = spec.xHeight;
                                if (Number.isFinite(spec.lineGap)) font.info.lineGap = spec.lineGap;
                                if (typeof spec.version === 'string' && spec.version.trim()) font.info.version = spec.version.trim();
                                if (Number.isFinite(spec.weightClass)) font.info.weightClass = Math.max(1, Math.min(1000, Math.round(spec.weightClass)));
                                if (Number.isFinite(spec.italicAngle)) font.info.italicAngle = spec.italicAngle;
                                if (typeof spec.description === 'string' && spec.description.trim()) font.info.description = spec.description.trim();
                                if (typeof spec.panose === 'string' && spec.panose.trim()) {
                                    const cleanPanose = spec.panose.trim();
                                    const panoseParts = cleanPanose.split(/[\s,]+/).map(Number);
                                    if (panoseParts.length === 10 && panoseParts.every(Number.isFinite)) {
                                        const ints = panoseParts.map(n => Math.max(0, Math.min(255, Math.round(n))));
                                        font.info.panose = (typeof font.info.panose === 'string') ? cleanPanose : ints;
                                    }
                                } else if (Array.isArray(spec.panose) && spec.panose.length === 10 && spec.panose.every(Number.isFinite)) {
                                    const ints = spec.panose.map(n => Math.max(0, Math.min(255, Math.round(n))));
                                    font.info.panose = (typeof font.info.panose === 'string') ? ints.join(' ') : ints;
                                }
                                if (typeof spec.designer === 'string' && spec.designer.trim()) font.info.designer = spec.designer.trim();
                                if (typeof spec.license === 'string' && spec.license.trim()) font.info.license = spec.license.trim();

                                if (spec.hinting && Array.isArray(spec.hinting.gasp) && typeof font.setHinting === 'function') {
                                    try {
                                        font.setHinting({ gasp: spec.hinting.gasp });
                                    } catch (_hintErr) {}
                                }

                                // Clear default [.notdef, space] so GIDs match OpenTypeCompiler exactly!
                                const rawFmt = String($escapedFmt || 'ttf').toLowerCase();
                                const fmt = (rawFmt === 'woff2') ? 'ttf' : rawFmt;
                                const rawGlyphs = Array.isArray(spec.glyphs) ? spec.glyphs : [];
                                font._data.glyphs = rawGlyphs.map(function(g, idx) {
                                    const adv = Number.isFinite(g.advanceWidth) ? Math.max(0, Math.min(65535, Math.round(g.advanceWidth))) : 0;
                                    const name = g.name || (idx === 0 ? '.notdef' : ('gid_' + idx));
                                    const contours = Array.isArray(g.contours)
                                        ? g.contours.map(c => Array.isArray(c) ? c.filter(pt => !pt || pt.type !== 'Z') : c).filter(c => Array.isArray(c) && c.length > 0)
                                        : [];
                                    let minX = Infinity;
                                    for (let ci = 0; ci < contours.length; ci++) {
                                        const c = contours[ci];
                                        for (let pi = 0; pi < c.length; pi++) {
                                            const pt = c[pi];
                                            if (!pt) continue;
                                            if (Number.isFinite(pt.x) && pt.x < minX) minX = pt.x;
                                            if (Number.isFinite(pt.x1) && pt.x1 < minX) minX = pt.x1;
                                            if (Number.isFinite(pt.x2) && pt.x2 < minX) minX = pt.x2;
                                        }
                                    }
                                    const entry = {
                                        name: name,
                                        advanceWidth: adv,
                                        leftSideBearing: Number.isFinite(minX) ? Math.round(minX) : 0,
                                        contours: contours
                                    };
                                    if ((fmt === 'otf' || fmt === 'cff') && contours.length > 0) {
                                        entry.charString = globalThis.FontFlux.compileCharString(contours);
                                    }
                                    if (name !== '.notdef') {
                                        if (g.unicode !== undefined && g.unicode !== null && g.unicode > 0) entry.unicode = g.unicode;
                                        if (Array.isArray(g.unicodes) && g.unicodes.length > 0) {
                                            const filtered = g.unicodes.filter(u => u > 0);
                                            if (filtered.length > 0) entry.unicodes = filtered;
                                        }
                                    }
                                    if (Number.isFinite(g.advanceHeight)) entry.advanceHeight = Math.max(0, Math.round(g.advanceHeight));
                                    if (Number.isFinite(g.topSideBearing)) entry.topSideBearing = Math.round(g.topSideBearing);
                                    return entry;
                                });

                                const hasFeatureTables = spec.features && (spec.features.GDEF || spec.features.GSUB || spec.features.GPOS);
                                if (hasFeatureTables) {
                                    // Delete kerning/substitutions (do NOT set to []) so FontFlux preserves injected GPOS kern verbatim.
                                    delete font._data.kerning;
                                    delete font._data.kerningClasses;
                                    delete font._data.substitutions;
                                    const cleanFeatures = {};
                                    if (spec.features.GDEF) cleanFeatures.GDEF = spec.features.GDEF;
                                    if (spec.features.GSUB) cleanFeatures.GSUB = spec.features.GSUB;
                                    if (spec.features.GPOS) cleanFeatures.GPOS = spec.features.GPOS;
                                    font.setFeatures(cleanFeatures);
                                } else {
                                    (spec.substitutions || []).forEach(s => font.addSubstitution(s));
                                    (spec.kerning || []).forEach(k => font.addKerning(k));
                                }

                                if (Array.isArray(spec.palettes) && spec.palettes.length > 0 &&
                                    Array.isArray(spec.colorGlyphs) && spec.colorGlyphs.length > 0) {
                                    try {
                                        if (typeof font.addPalette === 'function') font.addPalette(spec.palettes[0]);
                                        if (typeof font.addColorGlyph === 'function') {
                                            for (const cg of spec.colorGlyphs) {
                                                try {
                                                    font.addColorGlyph(cg);
                                                } catch (_cgErr) {}
                                            }
                                        }
                                    } catch (_colorErr) {}
                                }

                                const buf = font.export({ format: fmt });
                                const bytes = new Uint8Array(buf);
                                const magic = Array.from(bytes.slice(0, 4)).map(b => b.toString(16).padStart(2, '0')).join('');
                                const b64 = globalThis.__gmToBase64(buf);
                                if (b64.length <= $CHUNK_CHARS) {
                                    return JSON.stringify({ ok: true, format: fmt, byteLength: bytes.length, magicHex: magic, base64: b64 });
                                }
                                globalThis.__gmExportB64 = b64;
                                return JSON.stringify({ ok: true, format: fmt, byteLength: bytes.length, magicHex: magic, base64: 'CHUNKED:' + b64.length });
                            } catch (e) {
                                const msg = (e && e.stack) ? String(e.stack) : String(e);
                                return JSON.stringify({ ok: false, error: 'FontFlux compile error: ' + msg });
                            }
                        })();
                    """.trimIndent()
                    val meta = isolate.evaluateJavaScriptAsync(compileScript).await()
                    val parsedMeta = json.decodeFromString<FontCompileResult>(meta)
                    rawResult = if (parsedMeta.ok && parsedMeta.base64.startsWith("CHUNKED:")) {
                        val total = parsedMeta.base64.removePrefix("CHUNKED:").toIntOrNull() ?: 0
                        val fullB64 = readChunkedString(isolate, "__gmExportB64", total)
                        json.encodeToString(FontCompileResult.serializer(), parsedMeta.copy(base64 = fullB64))
                    } else {
                        meta
                    }
                } finally {
                    isolate.close()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext FontCompileResult(
                ok = false,
                error = "JavaScriptEngine compile failure (${t::class.simpleName}): ${t.message}"
            )
        } finally {
            sandbox?.close()
        }

        return@withContext try {
            json.decodeFromString<FontCompileResult>(rawResult).copy(elapsedMs = elapsed)
        } catch (t: Throwable) {
            FontCompileResult(ok = false, error = "Bad isolate JSON: ${rawResult.take(320)} (${t.message})")
        }
    }

    /**
     * Parses a binary font (.ttf / .otf / .woff) inside an ephemeral V8 isolate and extracts
     * a normalized JSON snapshot consumed by [com.glyphrstudio.mobile.core.fontio.FontFluxJsonImporter].
     *
     * Avoids `font.getGlyphContours(g.name)` name-collision bugs by resolving composite contours
     * directly by glyph index, preserves ALL unencoded glyphs, uses `??` so metric `0` values
     * are preserved, and exports full `features` (`GDEF`/`GPOS`) plus `vhea`/`vmtx` metrics.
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
        if (fontBytes.isEmpty()) {
            return@withContext FontCompileResult(
                ok = false,
                error = "Font file is empty (0 bytes)."
            )
        }
        var sandbox: JavaScriptSandbox? = null
        var importedPayload = ""
        var importedError = ""
        val elapsed = try {
            measureTimeMillis {
                val bundleJs = context.assets.open("font-flux-js.js").bufferedReader().use { it.readText() }
                sandbox = JavaScriptSandbox.createConnectedInstanceAsync(context).await()
                val isolate = createConfiguredIsolate(sandbox!!)
                try {
                    isolate.evaluateJavaScriptAsync(POLYFILLS_JS).await()
                    isolate.evaluateJavaScriptAsync(bundleJs).await()
                    loadBytesIntoIsolate(sandbox!!, isolate, "fontBytes", fontBytes, "__gmFontBytes")
                    val importScript = """
                        (function() {
                            try {
                                const out = globalThis.__gmFontBytes;
                                globalThis.__gmFontBytes = null;
                                if (!out || out.byteLength < 12) {
                                    throw new Error('Truncated font binary (' + (out ? out.byteLength : 0) + ' bytes)');
                                }
                                const font = globalThis.FontFlux.open(out);
                                const info = font.info || {};
                                const rawGlyphs = font.glyphs || (font._data && font._data.glyphs) || [];
                                const nameToGlyph = new Map();
                                for (let i = 0; i < rawGlyphs.length; i++) {
                                    const rg = rawGlyphs[i];
                                    if (rg && rg.name && !nameToGlyph.has(rg.name)) nameToGlyph.set(rg.name, rg);
                                }
                                const flatCache = new Array(rawGlyphs.length);
                                const visiting = new Set();

                                function round2(v) {
                                    return Number.isFinite(v) ? Math.round(v * 100) / 100 : v;
                                }

                                function flattenGlyph(g, idx, depth) {
                                    if (!g || depth > 16) return [];
                                    if (idx >= 0 && flatCache[idx]) return flatCache[idx];
                                    if (idx >= 0 && visiting.has(idx)) return [];
                                    if (!g.components || g.components.length === 0) {
                                        const base = Array.isArray(g.contours) ? g.contours : [];
                                        if (idx >= 0) flatCache[idx] = base;
                                        return base;
                                    }
                                    if (idx >= 0) visiting.add(idx);
                                    const outContours = Array.isArray(g.contours) ? g.contours.slice() : [];
                                    for (let ci = 0; ci < g.components.length; ci++) {
                                        const comp = g.components[ci];
                                        const tIdx = (comp.glyphIndex !== undefined && rawGlyphs[comp.glyphIndex]) ? comp.glyphIndex : -1;
                                        const target = tIdx >= 0 ? rawGlyphs[tIdx] : (comp.glyphName != null ? nameToGlyph.get(comp.glyphName) : null);
                                        if (!target) continue;
                                        const child = flattenGlyph(target, tIdx, depth + 1);
                                        const t = comp.transform || {};
                                        let a = 1, b = 0, c = 0, d = 1;
                                        if (typeof t.scale === 'number') {
                                            a = t.scale;
                                            d = t.scale;
                                        } else {
                                            a = t.xScale ?? t.a ?? t.scaleX ?? t.xx ?? 1;
                                            d = t.yScale ?? t.d ?? t.scaleY ?? t.yy ?? 1;
                                            b = t.scale01 ?? t.b ?? t.xy ?? 0;
                                            c = t.scale10 ?? t.c ?? t.yx ?? 0;
                                        }
                                        let dx = 0, dy = 0;
                                        if (comp.flags && comp.flags.argsAreXYValues === false) {
                                            const parentPts = outContours.flat();
                                            const childPts = child.flat();
                                            const pPt = parentPts[comp.argument1];
                                            const cPt = childPts[comp.argument2];
                                            if (pPt && cPt && Number.isFinite(pPt.x) && Number.isFinite(cPt.x)) {
                                                dx = pPt.x - (a * cPt.x + c * cPt.y);
                                                dy = pPt.y - (b * cPt.x + d * cPt.y);
                                            }
                                        } else {
                                            dx = comp.dx ?? comp.argument1 ?? t.dx ?? 0;
                                            dy = comp.dy ?? comp.argument2 ?? t.dy ?? 0;
                                            if (comp.flags && comp.flags.scaledComponentOffset) {
                                                const sdx = a * dx + c * dy;
                                                const sdy = b * dx + d * dy;
                                                dx = sdx;
                                                dy = sdy;
                                            }
                                        }
                                        if (comp.flags && comp.flags.roundXYToGrid) {
                                            dx = Math.round(dx);
                                            dy = Math.round(dy);
                                        }
                                        for (let k = 0; k < child.length; k++) {
                                            const contour = child[k];
                                            if (!Array.isArray(contour)) continue;
                                            outContours.push(contour.map(pt => {
                                                if (pt && typeof pt.type === 'string') {
                                                    const np = Object.assign({}, pt);
                                                    if (pt.x !== undefined && pt.y !== undefined) {
                                                        np.x = round2(a * pt.x + c * pt.y + dx);
                                                        np.y = round2(b * pt.x + d * pt.y + dy);
                                                    }
                                                    if (pt.x1 !== undefined && pt.y1 !== undefined) {
                                                        np.x1 = round2(a * pt.x1 + c * pt.y1 + dx);
                                                        np.y1 = round2(b * pt.x1 + d * pt.y1 + dy);
                                                    }
                                                    if (pt.x2 !== undefined && pt.y2 !== undefined) {
                                                        np.x2 = round2(a * pt.x2 + c * pt.y2 + dx);
                                                        np.y2 = round2(b * pt.x2 + d * pt.y2 + dy);
                                                    }
                                                    return np;
                                                }
                                                return {
                                                    x: round2(a * pt.x + c * pt.y + dx),
                                                    y: round2(b * pt.x + d * pt.y + dy),
                                                    onCurve: pt.onCurve !== false
                                                };
                                            }));
                                        }
                                    }
                                    if (idx >= 0) {
                                        visiting.delete(idx);
                                        flatCache[idx] = outContours;
                                    }
                                    return outContours;
                                }

                                const glyphs = rawGlyphs.map((g, idx) => {
                                    let contours = [];
                                    try {
                                        contours = flattenGlyph(g, idx, 0);
                                    } catch (ce) {
                                        contours = Array.isArray(g.contours) ? g.contours : [];
                                    }
                                    const uSingle = (g.unicode !== undefined && g.unicode !== null)
                                        ? g.unicode
                                        : (Array.isArray(g.unicodes) && g.unicodes.length > 0 ? g.unicodes[0] : null);
                                    const entry = {
                                        index: idx,
                                        name: g.name || (idx === 0 ? '.notdef' : ('gid_' + idx)),
                                        unicode: uSingle,
                                        advanceWidth: Number.isFinite(g.advanceWidth) ? round2(g.advanceWidth) : 0,
                                        contours: contours
                                    };
                                    if (Array.isArray(g.unicodes) && (g.unicodes.length > 1 || (g.unicodes.length === 1 && g.unicodes[0] !== uSingle))) {
                                        entry.unicodes = g.unicodes;
                                    }
                                    if (Number.isFinite(g.advanceHeight)) entry.advanceHeight = round2(g.advanceHeight);
                                    if (Number.isFinite(g.topSideBearing)) entry.topSideBearing = round2(g.topSideBearing);
                                    return entry;
                                });

                                const kerning = (typeof font.listKerning === 'function' ? font.listKerning() : []) || [];
                                const kerningClasses = (font._data && Array.isArray(font._data.kerningClasses)) ? font._data.kerningClasses : [];
                                const substitutions = (typeof font.listSubstitutions === 'function' ? font.listSubstitutions() : (font._data && font._data.substitutions) || []) || [];
                                const features = (typeof font.getFeatures === 'function' ? font.getFeatures() : (font._data && font._data.features) || {}) || {};
                                const hasVertical = !!(font._data && font._data.tables && (font._data.tables.vhea || font._data.tables.vmtx));

                                const payload = {
                                    family: info.familyName ?? info.family ?? info.fontFamily ?? 'Imported Font',
                                    styleName: info.styleName ?? info.subfamily ?? 'Regular',
                                    unitsPerEm: info.unitsPerEm ?? 1000,
                                    ascender: info.ascender ?? 800,
                                    descender: info.descender ?? -200,
                                    capHeight: info.capHeight ?? null,
                                    xHeight: info.xHeight ?? null,
                                    hasVertical: hasVertical,
                                    glyphs: glyphs,
                                    kerning: kerning.slice(0, 8000),
                                    kerningClasses: kerningClasses.slice(0, 64),
                                    substitutions: substitutions.slice(0, 4000),
                                    features: {
                                        GDEF: features.GDEF || null,
                                        GPOS: features.GPOS || null
                                    }
                                };
                                let jsonStr;
                                try {
                                    jsonStr = JSON.stringify(payload);
                                } catch (serErr) {
                                    // Extremely large fonts: drop raw GPOS table so glyphs, substitutions, and kerning still import!
                                    payload.features = { GDEF: null, GPOS: null };
                                    jsonStr = JSON.stringify(payload);
                                }
                                // Never double-encode inside another JSON object — return directly or stream in 512 KB slices!
                                if (jsonStr.length <= $CHUNK_CHARS) {
                                    return 'INLINE:' + jsonStr;
                                }
                                globalThis.__gmImportJson = jsonStr;
                                return 'CHUNKED:' + jsonStr.length;
                            } catch (e) {
                                const msg = (e && e.stack) ? String(e.stack) : String(e);
                                return 'ERR:' + msg;
                            }
                        })();
                    """.trimIndent()
                    val header = isolate.evaluateJavaScriptAsync(importScript).await()
                    when {
                        header.startsWith("ERR:") -> importedError = "FontFlux parse error: ${header.removePrefix("ERR:")}"
                        header.startsWith("INLINE:") -> importedPayload = header.removePrefix("INLINE:")
                        header.startsWith("CHUNKED:") -> {
                            val total = header.removePrefix("CHUNKED:").toIntOrNull() ?: 0
                            importedPayload = readChunkedString(isolate, "__gmImportJson", total)
                        }
                        else -> importedError = "Unexpected import response: ${header.take(240)}"
                    }
                } finally {
                    isolate.close()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext FontCompileResult(
                ok = false,
                error = "JavaScriptEngine import failure (${t::class.simpleName}): ${t.message}"
            )
        } finally {
            sandbox?.close()
        }
        return@withContext if (importedError.isNotEmpty()) {
            FontCompileResult(ok = false, error = importedError, elapsedMs = elapsed)
        } else {
            FontCompileResult(ok = true, payload = importedPayload, elapsedMs = elapsed)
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
