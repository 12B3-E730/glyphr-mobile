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

                                // Clear default [.notdef, space] so GIDs match OpenTypeCompiler exactly!
                                const rawGlyphs = Array.isArray(spec.glyphs) ? spec.glyphs : [];
                                font._data.glyphs = rawGlyphs.map(function(g, idx) {
                                    const adv = Number.isFinite(g.advanceWidth) ? Math.max(0, Math.min(65535, Math.round(g.advanceWidth))) : 0;
                                    const entry = {
                                        name: g.name || (idx === 0 ? '.notdef' : ('gid_' + idx)),
                                        advanceWidth: adv,
                                        contours: Array.isArray(g.contours)
                                            ? g.contours.map(c => Array.isArray(c) ? c.filter(pt => !pt || pt.type !== 'Z') : c).filter(c => Array.isArray(c) && c.length > 0)
                                            : []
                                    };
                                    if (g.unicode !== undefined && g.unicode !== null) entry.unicode = g.unicode;
                                    if (Array.isArray(g.unicodes) && g.unicodes.length > 0) entry.unicodes = g.unicodes;
                                    if (Number.isFinite(g.advanceHeight)) entry.advanceHeight = Math.max(0, Math.round(g.advanceHeight));
                                    if (Number.isFinite(g.topSideBearing)) entry.topSideBearing = Math.round(g.topSideBearing);
                                    return entry;
                                });

                                const hasFeatureTables = spec.features && (spec.features.GDEF || spec.features.GSUB || spec.features.GPOS);
                                if (hasFeatureTables) {
                                    // Leave kerning & substitutions empty so FontFlux preserves injected binary tables verbatim.
                                    font._data.kerning = [];
                                    font._data.substitutions = [];
                                    const cleanFeatures = {};
                                    if (spec.features.GDEF) cleanFeatures.GDEF = spec.features.GDEF;
                                    if (spec.features.GSUB) cleanFeatures.GSUB = spec.features.GSUB;
                                    if (spec.features.GPOS) cleanFeatures.GPOS = spec.features.GPOS;
                                    font.setFeatures(cleanFeatures);
                                } else {
                                    (spec.substitutions || []).forEach(s => font.addSubstitution(s));
                                    (spec.kerning || []).forEach(k => font.addKerning(k));
                                }

                                const fmt = String($escapedFmt || 'ttf').toLowerCase();
                                const buf = font.export({ format: fmt });
                                const bytes = new Uint8Array(buf);
                                const magic = Array.from(bytes.slice(0, 4)).map(b => b.toString(16).padStart(2, '0')).join('');
                                return JSON.stringify({
                                    ok: true,
                                    format: fmt,
                                    byteLength: bytes.length,
                                    magicHex: magic,
                                    base64: globalThis.__gmToBase64(buf)
                                });
                            } catch (e) {
                                const msg = (e && e.stack) ? String(e.stack) : String(e);
                                return JSON.stringify({ ok: false, error: 'FontFlux compile error: ' + msg });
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
                                if (out.byteLength < 12) {
                                    throw new Error('Truncated font binary (' + out.byteLength + ' bytes)');
                                }
                                const font = globalThis.FontFlux.open(out);
                                const info = font.info || {};
                                const rawGlyphs = font.glyphs || (font._data && font._data.glyphs) || [];

                                function flattenGlyph(g, depth) {
                                    if (!g || depth > 16) return [];
                                    if (!g.components || g.components.length === 0) {
                                        return Array.isArray(g.contours) ? g.contours : [];
                                    }
                                    const outContours = Array.isArray(g.contours) ? g.contours.slice() : [];
                                    for (let ci = 0; ci < g.components.length; ci++) {
                                        const comp = g.components[ci];
                                        const target = (comp.glyphIndex !== undefined && rawGlyphs[comp.glyphIndex])
                                            ? rawGlyphs[comp.glyphIndex]
                                            : (comp.glyphName != null ? rawGlyphs.find(x => x && x.name === comp.glyphName) : null);
                                        if (!target) continue;
                                        const child = flattenGlyph(target, depth + 1);
                                        const t = comp.transform || {};
                                        const a = t.a ?? t.scaleX ?? 1;
                                        const b = t.b ?? t.scale01 ?? 0;
                                        const c = t.c ?? t.scale10 ?? 0;
                                        const d = t.d ?? t.scaleY ?? 1;
                                        const dx = comp.dx ?? comp.argument1 ?? t.dx ?? 0;
                                        const dy = comp.dy ?? comp.argument2 ?? t.dy ?? 0;
                                        for (let k = 0; k < child.length; k++) {
                                            const contour = child[k];
                                            if (!Array.isArray(contour)) continue;
                                            outContours.push(contour.map(pt => {
                                                if (pt && typeof pt.type === 'string') {
                                                    const np = Object.assign({}, pt);
                                                    if (pt.x !== undefined && pt.y !== undefined) {
                                                        np.x = a * pt.x + c * pt.y + dx;
                                                        np.y = b * pt.x + d * pt.y + dy;
                                                    }
                                                    if (pt.x1 !== undefined && pt.y1 !== undefined) {
                                                        np.x1 = a * pt.x1 + c * pt.y1 + dx;
                                                        np.y1 = b * pt.x1 + d * pt.y1 + dy;
                                                    }
                                                    if (pt.x2 !== undefined && pt.y2 !== undefined) {
                                                        np.x2 = a * pt.x2 + c * pt.y2 + dx;
                                                        np.y2 = b * pt.x2 + d * pt.y2 + dy;
                                                    }
                                                    return np;
                                                }
                                                return {
                                                    x: a * pt.x + c * pt.y + dx,
                                                    y: b * pt.x + d * pt.y + dy,
                                                    onCurve: pt.onCurve !== false
                                                };
                                            }));
                                        }
                                    }
                                    return outContours;
                                }

                                const glyphs = rawGlyphs.map((g, idx) => {
                                    let contours = [];
                                    try {
                                        contours = flattenGlyph(g, 0);
                                    } catch (ce) {
                                        contours = Array.isArray(g.contours) ? g.contours : [];
                                    }
                                    const entry = {
                                        index: idx,
                                        name: g.name || (idx === 0 ? '.notdef' : ('gid_' + idx)),
                                        unicode: (g.unicode !== undefined && g.unicode !== null)
                                            ? g.unicode
                                            : (Array.isArray(g.unicodes) && g.unicodes.length > 0 ? g.unicodes[0] : null),
                                        unicodes: Array.isArray(g.unicodes) ? g.unicodes : (g.unicode != null ? [g.unicode] : []),
                                        advanceWidth: Number.isFinite(g.advanceWidth) ? g.advanceWidth : 0,
                                        contours: contours
                                    };
                                    if (Number.isFinite(g.advanceHeight)) entry.advanceHeight = g.advanceHeight;
                                    if (Number.isFinite(g.topSideBearing)) entry.topSideBearing = g.topSideBearing;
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
                                    kerningClasses: kerningClasses.slice(0, 32),
                                    substitutions: substitutions.slice(0, 4000),
                                    features: {
                                        GDEF: features.GDEF || null,
                                        GPOS: features.GPOS || null
                                    }
                                };
                                const jsonStr = JSON.stringify(payload);
                                return JSON.stringify({ ok: true, format: jsonStr, payload: jsonStr, base64: '' });
                            } catch (e) {
                                const msg = (e && e.stack) ? String(e.stack) : String(e);
                                return JSON.stringify({ ok: false, error: 'FontFlux parse error: ' + msg });
                            }
                        })();
                    """.trimIndent()
                    rawResult = isolate.evaluateJavaScriptAsync(importScript).await()
                } finally {
                    isolate.close()
                }
            }
        } catch (t: Throwable) {
            return@withContext FontCompileResult(
                ok = false,
                error = "JavaScriptEngine import failure (${t::class.simpleName}): ${t.message}"
            )
        } finally {
            sandbox?.close()
        }
        return@withContext try {
            json.decodeFromString<FontCompileResult>(rawResult).copy(elapsedMs = elapsed)
        } catch (t: Throwable) {
            FontCompileResult(ok = false, error = "Bad import JSON: ${rawResult.take(320)} (${t.message})")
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
