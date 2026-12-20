// Local game window only. Keep the engine in charge of rendering and advancing.
(function(session) {
    'use strict';
    if (location.protocol !== 'http:' || !/^(localhost|127\.0\.0\.1)$/.test(location.hostname)) return '';
    if (window.__galText) window.__galText.stop();
    var undo = [], pending = new Map(), serial = 0, live = true;
    function wrap(target, key, make) {
        var original = target[key], replacement = make(original);
        target[key] = replacement;
        undo.push(function() { if (target[key] === replacement) target[key] = original; });
    }
    function finish(id, values) {
        var job = pending.get(id);
        if (!job) return;
        pending.delete(id);
        clearTimeout(job.timer);
        job.done(values);
    }
    function request(lines, apply) {
        var parts = [], total = 0;
        // Keep escape sequences, pauses, formatting, substitutions and line breaks verbatim.
        var runs = lines.map(function(line) {
            return line.split(/(\\(?:[a-z]+(?:\[[^\]\r\n]*\])?|.)|%[0-9]+|[\r\n]+)/gi)
                .map(function(piece, i) {
                    if (i % 2 || !/[a-z\u3040-\u30ff\u3400-\u9fff]/i.test(piece)) return piece;
                    var text = piece.trim(), index = parts.indexOf(text);
                    if (index < 0) { index = parts.push(text)-1; total += text.length; }
                    return function(values) {
                        var v = values[index];
                        if (typeof v !== 'string' || !v.trim() || /[\\<>&\x00-\x1f]|%[0-9]/.test(v)) return piece;
                        return piece.replace(text, function() { return v; });
                    };
                });
        });
        if (!parts.length || total > 3000 || parts.length > 40 || pending.size >= 4) {
            apply(lines);
            return;
        }
        var id = ++serial;
        pending.set(id, {
            parts: parts, timer: setTimeout(function() { finish(id, []); }, 14000),
            done: function(values) {
                apply(runs.map(function(row) {
                    return row.map(function(p) { return typeof p === 'function' ? p(values) : p; }).join('');
                }));
            }
        });
    }

    var engine = '', proto = window.Window_Message && window.Window_Message.prototype;
    if (proto && typeof proto.update === 'function' && window.Game_Message) {
        engine = 'RPG Maker';
        var last, waiting = false;
        wrap(proto, 'update', function(update) {
            return function() {
                var m = window.$gameMessage;
                if (live && m && !m._scrollMode && !this._textState && !this.pause &&
                        Array.isArray(m._texts) && Array.isArray(m._choices) &&
                        (m._texts.length || m._choices.length)) {
                    var t = m._texts, c = m._choices, name = m._speakerName;
                    var lines = t.concat(c, name || '');
                    var signature = JSON.stringify(lines);
                    if (!last || last.t !== t || last.c !== c || last.signature !== signature) {
                        var batch = last = { t: t, c: c, signature: signature };
                        waiting = true;
                        if (!lines.every(function(x) { return typeof x === 'string'; })) waiting = false;
                        else request(lines, function(result) {
                            if (batch !== last) return;
                            waiting = false;
                            if (!live || m !== window.$gameMessage || m._texts !== t || m._choices !== c ||
                                signature !== JSON.stringify(t.concat(c, m._speakerName || ''))) return;
                            // Game_Message owns this copy. Never modify event data or callbacks.
                            var texts = m._texts = result.slice(0, t.length);
                            var choices = m._choices = result.slice(t.length, t.length + c.length);
                            if (name) m._speakerName = result[result.length-1];
                            last = { t: texts, c: choices, signature: JSON.stringify(result) };
                        });
                    }
                    if (waiting) return;
                }
                return update.apply(this, arguments);
            };
        });
    } else {
        var kag = window.TYRANO && window.TYRANO.kag;
        var ftag = kag && kag.ftag, tags = ftag && ftag.master_tag;
        if (!tags || !tags.text || typeof tags.text.start !== 'function') return '';
        engine = 'Tyrano';
        ['text', 'glink'].forEach(function(tag) {
            if (!tags[tag] || typeof tags[tag].start !== 'function') return;
            wrap(tags[tag], 'start', function(start) {
                return function(pm) {
                    var stat = kag.stat, key = tag === 'text' ? 'val' : 'text';
                    var value = pm && pm[key], self = this, args = Array.prototype.slice.call(arguments);
                    if (!live || !stat || stat.is_script || stat.is_html || stat.is_macro ||
                        typeof value !== 'string' || !value || /[<>]|&\w+;/.test(value))
                        return start.apply(self, args);
                    var index = ftag.current_order_index, scenario = stat.current_scenario;
                    request([value], function(out) {
                        if (kag.stat !== stat || ftag.current_order_index !== index ||
                            stat.current_scenario !== scenario) return;
                        if (out[0] !== value) {
                            args[0] = Object.assign({}, pm);
                            args[0][key] = out[0];
                        }
                        start.apply(self, args);
                    });
                };
            });
        });
    }
    window.__galText = {
        session: session,
        poll: function() {
            var entry = pending.entries().next();
            return entry.done ? [] : [entry.value[0], entry.value[1].parts];
        },
        resolve: finish,
        stop: function() {
            live = false;
            undo.forEach(function(fn) { fn(); });
            delete window.__galText;
            pending.forEach(function(_, id) { finish(id, []); });
        }
    };
    return engine;
})