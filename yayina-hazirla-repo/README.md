# yayina-hazirla

A Claude Code skill that remembers what an app needs before it ships, so you don't have to ✨

**English** • [Türkçe](README.tr.md)

[![License: MIT](https://img.shields.io/badge/License-MIT-85CED1?style=flat-square)](LICENSE)

"Yayına hazırla" is Turkish for "get it ready to ship". I kept asking for the same things in every app: pure black dialogs, smooth page transitions, a button that says why it is disabled. This skill puts them in one list. It comes from the code of four apps and from what I asked for while building them: [Kicker](https://github.com/lechixy/Kicker), [Lyri](https://github.com/lechixy/Lyri), [LechYTDLP](https://github.com/lechixy/LechYTDLP) and [Uplech](https://github.com/lechixy/Uplech).

> The skill and its checklist are written in Turkish.

## What it does

- **Checks an existing app.** It looks for each item in the code and the running app, shows only what is missing or half done, and asks which ones to do.
- **Starts a new app right.** The items that fit go into the plan from the beginning.
- **Helps with one part.** For a dialog, a settings page or a transition, it reads only that section.

It commits, pushes and publishes only when you ask.

## The checklist

74 items: 55 for every app, 19 for apps they fit.

| Section | Examples |
| --- | --- |
| Look | System, light and dark themes, AMOLED on Android, one color across logo, app and README |
| Motion | Nothing teleports, skeletons match the real content, reduced motion is respected |
| Use | Disabled buttons explain themselves, unfinished work continues |
| First start | A short welcome that can be skipped and notices permissions already given |
| Settings | Backup, reset, Turkish and English |
| About and updates | Changelog, in-app updates, one request for a GitHub star |
| Trust | Crash reports that can be turned off, no secrets in the repo |
| Repo and release | README in two languages, signed release workflow |

Read the [full list](skills/yayina-hazirla/references/liste.md).

## How to install

### As a plugin

Run these in Claude Code, one at a time:

```text
/plugin marketplace add lechixy/yayina-hazirla
```

```text
/plugin install yayina-hazirla@lechixy
```

### As a personal skill

Copy the `skills/yayina-hazirla` folder into `~/.claude/skills/`. On Windows that is `%USERPROFILE%\.claude\skills\`.

Use one of the two, not both, or the skill shows up twice.

## How to use

Open your app's project in Claude Code and say what you want:

```text
yayına hazırla
```

```text
sence bir eksik var mı, son son bak
```

You can also call it by name: `/yayina-hazirla` as a personal skill, `/yayina-hazirla:yayina-hazirla` as a plugin.

## Make it yours

The list is my taste. Fork the repo and change these:

| File | What is in it |
| --- | --- |
| [`SKILL.md`](skills/yayina-hazirla/SKILL.md) | When it runs and how it works |
| [`liste.md`](skills/yayina-hazirla/references/liste.md) | The checklist. **Z** is for every app, **U** for apps it fits |
| [`hareket.md`](skills/yayina-hazirla/references/hareket.md) | Animation durations and the files they come from |
| [`yayin.md`](skills/yayina-hazirla/references/yayin.md) | README order, release note style, release steps |

## Good to know

- Written for Android (Compose), WinUI 3 and GPUI apps. Many items fit other platforms too, but the motion values don't cover them.
- It does not check whether an app meets the law or store rules. Look at those separately.

## License

[MIT](LICENSE). Made by [lechixy](https://github.com/lechixy) with Claude.
