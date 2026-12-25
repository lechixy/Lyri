// Brings the lyric themes, their motions and the reference outputs over from the lechixynext checkout, then lists the
// site's lyric code that changed since the last sync, so you can see what still has to be ported by hand.
// Usage: node scripts/sync-from-site.cjs "<path to lechixynext>" [--ported]
//   --ported   the listed code has been ported: start the next list from the site's current commit
// It rebuilds the site's own public/lyrics/effects.json first and changes nothing else there.
const fs = require("node:fs");
const path = require("node:path");
const { execFileSync } = require("node:child_process");

const site = process.argv.slice(2).find(argument => !argument.startsWith("--"));
if (!site) throw new Error("Pass the path of the lechixynext checkout");
const root = path.resolve(site);
const app = path.resolve(__dirname, "..");
const run = (file, ...args) => execFileSync(process.execPath, [file, ...args], { cwd: root, stdio: ["ignore", "ignore", "inherit"] });
const git = (...args) => execFileSync("git", ["-C", root, ...args], { encoding: "utf8" }).trim();

run(path.join(root, "scripts/build-lyrics-effects.cjs"));
run(path.join(root, "scripts/export-lyric-themes.cjs"), "--out", app);
const { updated, themes, motions, letters } = JSON.parse(fs.readFileSync(path.join(root, "public/lyrics/effects.json"), "utf8"));
fs.writeFileSync(path.join(app, "app/src/main/assets/lyric-motions.json"), JSON.stringify({ updated, motions, letters }) + "\n");
run(path.join(__dirname, "export-parity-golden.cjs"), root);
console.log(`${themes.themes.length} themes, ${Object.keys(motions).length} symbol motions, ${Object.keys(letters).length} letter motions (${updated})`);

// Where each part of the site's lyric code lives in the app. null: the sync above already carries it over.
const ports = [
    [/^src\/utils\/(lyricThemes|lyricExpansion)\.ts$/, null],
    [/^src\/components\/activity\/_lyric(Scenes|Letters)\.scss$/, null],
    [/^src\/utils\/lyricEmphasis\.ts$/, "data/emphasis (themes come over by themselves; word matching does not)"],
    [/^src\/utils\/.*tunnel.*$/i, "data/tunnel, screens/nowplaying/tunnel"],
    [/^src\/utils\/.*lyric.*$/i, "data/lyrics"],
    [/^src\/components\/activity\/lyricWords\.tsx$/, "screens/nowplaying/sung, motion/Scatter.kt"],
    [/^src\/components\/activity\/Tunnel.*$/, "screens/nowplaying/tunnel"],
    [/^src\/components\/activity\/.*Lyrics.*$/, "screens/nowplaying (symbol motions come over by themselves; layout and word fill do not)"],
];
const state = path.join(__dirname, "site-sync.json");
const last = fs.existsSync(state) ? JSON.parse(fs.readFileSync(state, "utf8")).commit : null;
const changed = last ? git("diff", "--name-only", last, "--", "src").split("\n") : [];
const untracked = git("ls-files", "--others", "--exclude-standard", "--", "src").split("\n");
const byHand = [...new Set([...changed, ...untracked])].filter(Boolean)
    .map(file => [file, ports.find(([pattern]) => pattern.test(file))?.[1]]).filter(([, port]) => port);
console.log(byHand.length ? "\nChanged on the site, to port by hand:" : "\nNo lyric code changed on the site that needs porting.");
for (const [file, port] of byHand) console.log(`  ${file}\n      -> ${port}`);
if (byHand.length) console.log(`\nSee what changed with: git -C "${root}" diff ${last ?? ""} -- <file>\nRun again with --ported when it is done.`);
if (!last || process.argv.includes("--ported")) {
    fs.writeFileSync(state, JSON.stringify({ commit: git("rev-parse", "HEAD") }, null, 2) + "\n");
}
