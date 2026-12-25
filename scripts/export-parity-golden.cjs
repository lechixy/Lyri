// Writes reference outputs of the lechixy.dev lyric code, which the Kotlin ports must reproduce.
// Usage: node scripts/export-parity-golden.cjs <path to the lechixynext checkout>
// Writes app/src/test/resources/lyric-parity-golden.json here and changes nothing in lechixynext.
const fs = require("node:fs");
const path = require("node:path");

const site = process.argv[2];
if (!site) throw new Error("Pass the path of the lechixynext checkout");
const src = path.join(path.resolve(site), "src");
const ts = require(path.join(path.resolve(site), "node_modules/typescript"));
const extract = require(path.join(path.resolve(site), "node_modules/extract-colors"));

const element = (type, props, key) => ({ type, props: props ?? {}, key });
const jsx = { jsx: element, jsxs: element, Fragment: "fragment" };
const scss = { __esModule: true, default: new Proxy({}, { get: (_, name) => String(name) }) };
const hooks = new Proxy({ memo: component => component }, { get: (target, name) => target[name] ?? (() => undefined) });
const cache = new Map();

function load(file, append = "", overrides = {}) {
    const key = file + append;
    if (cache.has(key)) return cache.get(key);
    const exports = {};
    cache.set(key, exports);
    const { outputText } = ts.transpileModule(fs.readFileSync(path.join(src, file), "utf8") + append, {
        fileName: file,
        compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, jsx: ts.JsxEmit.ReactJSX, esModuleInterop: true },
    });
    const resolve = name => {
        if (overrides[name]) return overrides[name];
        if (name === "react/jsx-runtime") return jsx;
        if (name === "react" || name === "motion/react") return hooks;
        if (name.endsWith(".scss")) return scss;
        const base = name.startsWith(".") ? path.posix.join(path.posix.dirname(file), name) : name;
        return load([".ts", ".tsx"].map(ext => base + ext).find(candidate => fs.existsSync(path.join(src, candidate))));
    };
    new Function("exports", "require", outputText)(exports, resolve);
    return exports;
}

const lyrics = load("utils/lyrics.ts");
const emphasis = load("utils/lyricEmphasis.ts");
const words = load("components/activity/lyricWords.tsx", "\nexport { scatter, shards };");
const sweep = load("components/activity/lyricSweep.ts", "\nexport { monotone };");
const palette = load("utils/albumPalette.ts");
const tunnel = load("components/activity/TunnelLyrics.tsx", "\nexport { tunnelUnits, springTo, seeded };", {
    "./lyricWords": { ...words, renderLyricWords: (text, list, accents, shatter) => ({ text, words: list, accents, shatter: Boolean(shatter) }) },
});

const random = tunnel.seeded(20261224);
const between = (low, high) => Math.round(low + random() * (high - low));
const texts = [
    "(Bur'dan manzara farklı) Gördün", "Masumum (masumum), dışarıdan", "I love you [love you, baby]", "(only backing)", "(((nested) deep)) lead",
    "no brackets here", "(oh), (yeah) come back home", "Lalayla layla lay la lala", "boom, the whole world explodes", "Vay, vay, \"Ez geç\" diyen kim?",
    "in the ve bir la la la la la la la la", "dyin' for you, pretendin' I'm fine", "- ... -", "3,5 milyon la-la Ankara'ya", "kalbim (kalbim) seninle, her şey seninle",
    "I been tryna call", "uslanmaz bir çocuk gibi patlıyorum", "love", "(ah ah ah ah ah ah ah ah) love me forever", "can't stop, won't stop!", "أنا أحاول الاتصال",
    "yağmur yağıyor, seller akıyor", "Bir, bir, bir?", "you’re my 💙 baby (ooh ooh)", "geri dön bana (geri dön, geri dön) bu gece", "", "()",
];

function lineOf(text, startMs, mode) {
    const parts = text.match(/\S+\s*/g) ?? [];
    let cursor = startMs;
    const timed = parts.flatMap(part => {
        // Some words are split into two syllables, as some lyric files do.
        const pieces = mode === "syllables" && part.trim().length > 4 ? [part.slice(0, 2), part.slice(2)] : [part];
        return pieces.map(piece => {
            const length = mode === "fast" ? between(30, 140) : random() < 0.2 ? between(900, 2400) : between(90, 620);
            const word = { text: piece, startMs: cursor, endMs: cursor + length };
            cursor += length + (random() < 0.2 ? between(0, 120) : 0);
            return word;
        });
    });
    if (mode === "line" || !timed.length) return { text, startMs, endMs: startMs + 2600 };
    return { text, startMs, endMs: cursor, words: timed };
}

const songs = ["words", "syllables", "fast", "line"].map(mode => {
    let at = 500;
    return texts.filter(Boolean).map(text => {
        const line = lineOf(text, at, mode);
        at = line.endMs + (random() < 0.3 ? between(900, 5000) : between(0, 300));
        return line;
    });
});
const lines = songs.flat();

const contentOf = unit => unit.themed ? unit.content.props.children[1].props.children : unit.content;
const cueOf = cue => cue && [cue.theme, cue.startMs, cue.endMs, cue.automatic, cue.particles];
const number = value => Number(value.toFixed(6));

function image(size, stripes) {
    const data = [];
    for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
        const base = stripes[Math.floor((x + y) * stripes.length / (size * 2))];
        for (let channel = 0; channel < 3; channel++) data.push(Math.max(0, Math.min(255, base[channel] + between(-9, 9))));
        data.push(255);
    }
    return { width: size, height: size, data };
}
const images = [
    image(40, [[200, 40, 60], [20, 30, 90], [240, 220, 160], [90, 200, 160]]),
    image(40, [[10, 10, 10], [30, 30, 32], [128, 128, 128]]),
    image(40, [[250, 250, 250]]),
    image(48, [[255, 120, 0], [255, 60, 120], [80, 0, 160], [0, 0, 0], [0, 0, 0]]),
];

const strips = songs[0].slice(0, 14).filter(line => line.words).map(line => {
    const keys = [];
    let x = 0;
    for (const word of line.words) {
        const width = word.text.length * 11.5;
        const add = (time, reach) => {
            const last = keys[keys.length - 1];
            if (last && time <= last[0]) last[1] = Math.max(last[1], reach);
            else keys.push([time, Math.max(reach, last?.[1] ?? 0)]);
        };
        add(word.startMs, x);
        add(word.startMs + Math.max(1, word.endMs - word.startMs), x + width);
        x += width;
    }
    const span = line.endMs - line.startMs;
    const at = Array.from({ length: 24 }, (_, index) => Math.round(line.startMs - 100 + (span + 200) * index / 23));
    return { words: line.words, widths: line.words.map(word => word.text.length * 11.5), at, reach: at.map(ms => number(sweep.monotone(keys, ms))) };
});

const golden = {
    layers: lines.map(line => ({ line, ...lyrics.splitBackingVocals(line) })),
    effectWords: lines.map(line => ({ line, parts: emphasis.splitLyricEffectWords(line.text, line.words) })),
    accents: lines.filter(line => line.words).map(line => {
        const { threshold, ending } = words.lineAccents(line);
        return { words: line.words, threshold: number(threshold), ending: ending ?? null };
    }),
    scatter: [[0, 0, 1], [1200, 0, 4], [1200, 3, 4], [98765, 2, 7], [3123456789, 1, 5]].map(input => {
        const value = words.scatter(...input);
        return { input, value: ["--burst-x", "--burst-y", "--burst-spin", "--burst-delay"].map(name => Number.parseFloat(value[name])) };
    }),
    strips,
    spring: [[0, 0, 100, 16], [80, 0.4, 20, 33], [5, -1, 5, 8]].map(input => ({ input, value: tunnel.springTo(...input).map(number) })),
    songs: songs.map(song => ({
        lines: song,
        units: tunnel.tunnelUnits(song).map(unit => {
            const content = contentOf(unit);
            return {
                text: content.text, words: content.words, shatter: content.shatter, themed: unit.themed, backing: unit.backing, cue: cueOf(unit.cue) ?? null,
                startMs: unit.startMs, endMs: unit.endMs,
                place: [unit.x, unit.y, unit.curveX, unit.curveY, unit.exitX, unit.exitY, unit.spin].map(number), partner: unit.partner ?? null,
            };
        }),
    })),
    palettes: images.map(({ width, height, data }) => {
        const colors = extract.extractColorsFromImageData({ width, height, data }, {
            pixels: 40000, distance: 0.055, colorValidator: (_r, _g, _b, a = 255) => a > 200,
        });
        const pixels = [];
        for (let index = 0; index < data.length; index += 4) pixels.push(data[index] << 16 | data[index + 1] << 8 | data[index + 2]);
        return { pixels, accents: palette.getAlbumPalette(colors).accents };
    }),
};
const out = path.join(__dirname, "..", "app/src/test/resources/lyric-parity-golden.json");
fs.writeFileSync(out, JSON.stringify(golden) + "\n");
console.log(`wrote ${out}: ${lines.length} lines, ${golden.songs.reduce((sum, song) => sum + song.units.length, 0)} tunnel units`);
