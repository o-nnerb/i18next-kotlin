#!/usr/bin/env node
// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT
//
// Writes the locale tables behind the `relativetime` and `list` formatters: what `Intl.RelativeTimeFormat` and
// `Intl.ListFormat` answer, which is Unicode CLDR's data as the ICU at hand ships it. Taken from i18next-swift.
// Runs in Node.js, and in the JavaScriptCore shell of a Mac, which is told the CLDR release of its ICU:
//
//   scripts/generate-formatter-data.js lists > formatters/data/cldr-lists.tsv
//   jsc=/System/Library/Frameworks/JavaScriptCore.framework/Versions/A/Helpers/jsc
//   $jsc scripts/generate-formatter-data.js -- lists 48.0 > formatters/data/cldr-lists.tsv
//
// A table is a line `@ <tag>` followed by the rows that differ from what the locale inherits; one with none is left out.

'use strict';

var isNode = typeof process !== 'undefined' && !!process.versions;
var argv = isNode ? process.argv.slice(2) : Array.prototype.slice.call(arguments);
var write = isNode ? function (line) { process.stdout.write(line + '\n'); } : print;

var kind = argv[0];
var version = isNode ? process.versions.cldr : argv[1];
if ((kind !== 'lists' && kind !== 'relative-times') || !version) {
    throw new Error('usage: generate-formatter-data.js <lists|relative-times> [CLDR version, outside Node.js]');
}

// MARK: - Locales

var alphabet = 'abcdefghijklmnopqrstuvwxyz'.split('');
var pairs = [];
alphabet.forEach(function (a) { alphabet.forEach(function (b) { pairs.push(a + b); }); });

/** Whether the ICU has data of its own for `tag`: an unknown region or script is answered by a parent. */
function known(tag) {
    try { return new Intl.NumberFormat(tag).resolvedOptions().locale === tag; } catch (e) { return false; }
}

var languages = [];
pairs.forEach(function (two) {
    if (known(two)) languages.push(two);
    alphabet.forEach(function (c) { if (known(two + c)) languages.push(two + c); });
});

var regions = pairs.map(function (p) { return p.toUpperCase(); }).concat(['001', '150', '419']);
var scripts = ['Adlm', 'Arab', 'Beng', 'Cyrl', 'Deva', 'Guru', 'Hans', 'Hant', 'Latn', 'Mtei', 'Olck', 'Orya', 'Telu',
    'Tfng', 'Vaii'];
var tags = [];
languages.forEach(function (language) {
    var bases = [language];
    scripts.forEach(function (script) { if (known(language + '-' + script)) bases.push(language + '-' + script); });
    bases.forEach(function (base) {
        tags.push(base);
        regions.forEach(function (region) {
            // `zh-TW` is `zh-Hant-TW`, and the formatters look it up by that name.
            if (base === 'zh') return;
            if (known(base + '-' + region)) tags.push(base + '-' + region);
        });
    });
});
tags.sort();

/** The locale a table is inherited from when a tag has none. The formatters follow the same chain. */
function parent(tag) {
    var parts = tag.split('-');
    if (parts.length === 1) return null;
    var region = parts[1];
    var latinAmerica = 'AR BO BR BZ CL CO CR CU DO EC GT HN MX NI PA PE PR PY SV US UY VE'.split(' ');
    if (parts.length === 2 && parts[0] === 'es' && latinAmerica.indexOf(region) >= 0) return 'es-419';
    if (parts.length === 2 && parts[0] === 'pt' && region !== 'BR' && region !== 'PT') return 'pt-PT';
    return parts.slice(0, -1).join('-');
}

// MARK: - Lists

var types = { conjunction: 'c', disjunction: 'd', unit: 'u' };
var widths = ['long', 'short', 'narrow'];

/** One row `type|width|start|middle|end|pair` for each type and width, with `{0}` and `{1}` for the two parts. */
function listTable(tag) {
    // Hebrew joins a word of another script with a hyphen, which the formatter adds: its probes are Hebrew.
    var probe = tag.split('-')[0] === 'he' ? ['\u05D0', '\u05D1', '\u05D2', '\u05D3'] : ['A', 'B', 'C', 'D'];
    var rows = [];
    Object.keys(types).forEach(function (type) {
        widths.forEach(function (width) {
            var format = new Intl.ListFormat(tag, { type: type, style: width });
            var strip = function (items) { return format.format(items).replace(/[\u2068\u2069]/g, ''); };
            var four = strip(probe), two = strip(probe.slice(0, 2));
            var a = four.indexOf(probe[0]), b = four.indexOf(probe[1]);
            var c = four.indexOf(probe[2]), d = four.indexOf(probe[3]);
            var x = two.indexOf(probe[0]), y = two.indexOf(probe[1]);
            var shaped = a >= 0 && a < b && b < c && c < d && x >= 0 && x < y;
            if (!shaped) throw new Error('unexpected shape for ' + tag + ': ' + four + ' / ' + two);
            // What stands before the first item is part of `start`, and after the last one part of `end`.
            rows.push([types[type], width.charAt(0),
                four.slice(0, a) + '{0}' + four.slice(a + 1, b) + '{1}',
                '{0}' + four.slice(b + 1, c) + '{1}',
                '{0}' + four.slice(c + 1, d) + '{1}' + four.slice(d + 1),
                two.slice(0, x) + '{0}' + two.slice(x + 1, y) + '{1}' + two.slice(y + 1)].join('|'));
        });
    });
    return rows;
}

// MARK: - Relative times

var units = ['second', 'minute', 'hour', 'day', 'week', 'month', 'quarter', 'year'];
var samples = [0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 11, 12, 13, 20, 21, 22, 100, 101, 102, 111, 1000, 1000000,
    0.1, 0.5, 1.1, 1.5, 2.5, 10.5];

/**
 * One row `unit|key|long|short|narrow` per phrase, where the key is `f:<plural category>` (in 3 days),
 * `p:<category>` (3 days ago) or `n:<-2...2>` (`numeric: auto`: "tomorrow"), and `{0}` stands for the number. An empty
 * short is the long one, an empty narrow the short one, and a category without a row reads `other`'s.
 */
function relativeTimeTable(tag) {
    var plurals = new Intl.PluralRules(tag), numbers = new Intl.NumberFormat(tag);
    var representative = {};
    samples.forEach(function (n) {
        var category = plurals.select(n);
        if (!(category in representative)) representative[category] = n;
    });
    var always = widths.map(function (w) { return new Intl.RelativeTimeFormat(tag, { style: w, numeric: 'always' }); });
    var auto = widths.map(function (w) { return new Intl.RelativeTimeFormat(tag, { style: w, numeric: 'auto' }); });
    function compact(texts) {
        var short = texts[1] === texts[0] ? '' : texts[1];
        var narrow = texts[2] === texts[1] ? '' : texts[2];
        return [texts[0], short, narrow].join('|');
    }
    var rows = [];
    units.forEach(function (unit) {
        [1, -1].forEach(function (sign) {
            var forms = {};
            Object.keys(representative).forEach(function (category) {
                var n = representative[category], shown = numbers.format(n);
                forms[category] = compact(always.map(function (format) {
                    var text = format.format(sign * n, unit);
                    if (text.indexOf('|') >= 0) throw new Error('separator in ' + text);
                    return text.replace(shown, '{0}');
                }));
            });
            var key = sign > 0 ? 'f:' : 'p:';
            ['zero', 'one', 'two', 'few', 'many', 'other'].forEach(function (category) {
                if (!(category in forms)) return;
                if (category !== 'other' && forms[category] === forms.other) return;
                rows.push([unit, key + category, forms[category]].join('|'));
            });
        });
        [-2, -1, 0, 1, 2].forEach(function (n) {
            var texts = auto.map(function (format) { return format.format(n, unit); });
            var plain = always.map(function (format) { return format.format(n, unit); });
            if (texts.join('|') !== plain.join('|')) rows.push([unit, 'n:' + n, compact(texts)].join('|'));
        });
    });
    return rows;
}

// MARK: - Output

var build = kind === 'lists' ? listTable : relativeTimeTable;
var service = kind === 'lists' ? Intl.ListFormat : Intl.RelativeTimeFormat;
var tables = {};
tags.forEach(function (tag) {
    if (service.supportedLocalesOf([tag]).length > 0) tables[tag] = build(tag).join('\n');
});

// A table only has the rows that differ from what it inherits. A row is told apart by its first two fields.
function rowsByKey(table) {
    var rows = {};
    table.split('\n').forEach(function (row) { rows[row.split('|', 2).join('|')] = row; });
    return rows;
}

// Parents come before their children: they have fewer ancestors.
function depth(tag) { var up = parent(tag); return up === null ? 0 : depth(up) + 1; }
var kept = {};
Object.keys(tables).sort(function (a, b) { return depth(a) - depth(b) || (a < b ? -1 : 1); }).forEach(function (tag) {
    var up = parent(tag);
    while (up !== null && !(up in tables)) up = parent(up);
    var own = rowsByKey(tables[tag]);
    var inherited = up === null ? {} : rowsByKey(tables[up]);
    var rows = Object.keys(own).filter(function (key) { return own[key] !== inherited[key]; })
        .map(function (key) { return own[key]; });
    // A row the parent has and this locale doesn't: a category reads `other` again, a name is taken away.
    Object.keys(inherited).filter(function (key) { return !(key in own); }).forEach(function (key) {
        var unit = key.split('|')[0], form = key.split('|')[1];
        var other = own[unit + '|' + form.charAt(0) + ':other'];
        rows.push(form.charAt(0) === 'n' ? key + '|' : key + other.slice(other.indexOf('|', unit.length + 1)));
    });
    if (rows.length > 0) kept[tag] = rows.join('\n');
});

var year = new Date().getUTCFullYear();
write('# Copyright (c) 1991-' + year + ' Unicode, Inc.');
write('# SPDX-License-Identifier: Unicode-3.0');
write('# Derived from the Unicode CLDR data. See https://www.unicode.org/license.txt for the terms of use.');
write('# From CLDR ' + version + '.');
write('# GENERATED by scripts/generate-formatter-data.js. Do not edit.');
Object.keys(kept).sort().forEach(function (tag) { write('@ ' + tag + '\n' + kept[tag]); });
