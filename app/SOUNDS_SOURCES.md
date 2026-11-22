# StorePOS — Professional Sound Packs: Sources & Mapping

Prepared: 2026-10-24 · Staging: `~/workspace/projects/codmajec-sounds/` (app source tree untouched)

## Source packs (all Kenney — official site kenney.nl)

| Pack | Source page | Download URL used | Files | License evidence |
|---|---|---|---|---|
| Interface Sounds (1.0, 2020) | https://kenney.nl/assets/interface-sounds | https://kenney.nl/media/pages/assets/interface-sounds/fa43c1dd4d-1677589452/kenney_interface-sounds.zip (834,536 B) | 100 | Page meta: “Download this package (100 assets) for free, CC0 licensed!” + bundled `License.txt`: “License: (Creative Commons Zero, CC0) — This content is free to use in personal, educational and commercial projects. Support us by crediting Kenney or www.kenney.nl (this is not mandatory)” |
| UI Audio (1.0) | https://kenney.nl/assets/ui-audio | https://kenney.nl/media/pages/assets/ui-audio/490d233f68-1677590494/kenney_ui-audio.zip (411,949 B) | 50 | Page meta: “Download this package (50 assets) for free, CC0 licensed!” + bundled `License.txt` (same CC0 text) |
| Digital Audio (1.0) | https://kenney.nl/assets/digital-audio | https://kenney.nl/media/pages/assets/digital-audio/216eac4753-1677590265/kenney_digital-audio.zip (990,367 B) | 60 | Pack page lists “License: Creative Commons CC0” + page meta “(60 assets) for free, CC0 licensed!” + bundled `License.txt` (same CC0 text) |

**License: CC0 1.0 Universal (public domain dedication)** — commercial use allowed, no attribution required. Credit line kept here voluntarily per Kenney's (non-mandatory) request: *Sounds: Kenney (www.kenney.nl), CC0.*

Downloaded ZIPs and extracted originals are kept under `downloads/` (`downloads/extracted/…`, including each pack's `License.txt`).

## Processing applied to every chosen file
- Re-encoded to **OGG Vorbis**, quality 4, 44.1 kHz (`libvorbis`) — all outputs are well under the 60 KB/file cap.
- Loudness-normalized with ffmpeg `loudnorm` (I = −14 LUFS, TP = −1, LRA = 11), matching the packs spec.
- Two deliberate edits, noted per-file below: Pack B `scan` (a 0.66 s pure
...[truncated 3727 chars] tone) was trimmed to a 0.20 s beep with a 50 ms fade-out, and Pack B `delete` (a 1.43 s trash sweep) was trimmed to 0.90 s with a 50 ms fade-out. No other edits.

## Pack A — «احترافية هادئة» (quiet) — all from Interface Sounds
Originals live in the ZIP under `Audio/`. Total: **62,146 B** for 10 files.

| Event | Output | Original file | Duration (orig) | Size | Note |
|---|---|---|---|---|---|
| CLICK | pack_a/click.ogg | click_001.ogg | 0.10 s | 4,497 B | Soft premium click |
| ADD_TO_CART | pack_a/add_to_cart.ogg | drop_002.ogg | 0.19 s | 6,028 B | Item “dropped in” |
| SALE_COMPLETE | pack_a/sale_complete.ogg | confirmation_002.ogg | 0.54 s | 7,132 B | Fullest confirmation variant |
| PAYMENT | pack_a/payment.ogg | confirmation_001.ogg | 0.29 s | 4,766 B | Shorter confirmation — distinct from sale |
| DELETE | pack_a/delete.ogg | back_001.ogg | 0.06 s | 4,653 B | Reverse/undo sweep = remove |
| ERROR | pack_a/error.ogg | error_001.ogg | 0.16 s | 6,798 B | Canonical error tone |
| SCAN | pack_a/scan.ogg | bong_001.ogg | 0.12 s | 4,230 B | Soft beep-like tone (see Weak fits) |
| PRINT | pack_a/print.ogg | scroll_001.ogg | 1.00 s | 12,608 B | Paper-scroll whoosh = paper feed |
| BACKUP_DONE | pack_a/backup_done.ogg | confirmation_004.ogg | 0.49 s | 5,980 B | Confirmation variant distinct from sale/payment |
| UNLOCK | pack_a/unlock.ogg | open_001.ogg | 0.15 s | 5,454 B | Literal “open” |

## Pack B — «كاشير كلاسيكية» (register) — UI Audio + Digital Audio
Originals in each ZIP under `Audio/`. Total: **77,479 B** for 10 files.

| Event | Output | Original file (pack) | Duration | Size | Note |
|---|---|---|---|---|---|
| CLICK | pack_b/click.ogg | click1.ogg (UI Audio) | 0.09 s | 6,001 B | Crisp classic UI click |
| ADD_TO_CART | pack_b/add_to_cart.ogg | pepSound2.ogg (Digital) | 0.55 s | 6,453 B | Peppy positive chirp |
| SALE_COMPLETE | pack_b/sale_complete.ogg | threeTone1.ogg (Digital) | 0.83 s | 8,459 B | Three-tone success chime, register-like |
| PAYMENT | pack_b/payment.ogg | twoTone1.ogg (Digital) | 0.72 s | 8,072 B | Two-tone “accepted” — distinct from sale |
| DELETE | pack_b/delete.ogg | spaceTrash5.ogg (Digital) | 1.43 s → trimmed 0.90 s | 10,524 B | Literal trash sound, shortest variant, trimmed |
| ERROR | pack_b/error.ogg | lowDown.ogg (Digital) | 0.78 s | 6,472 B | Descending low tone — unmistakably negative |
| SCAN | pack_b/scan.ogg | tone1.ogg (Digital) | 0.66 s → trimmed 0.20 s | 4,915 B | Pure single tone = true scanner beep |
| PRINT | pack_b/print.ogg | switch33.ogg (UI Audio) | 0.51 s | 11,179 B | Longest mechanical switch = printer mechanism |
| BACKUP_DONE | pack_b/backup_done.ogg | highUp.ogg (Digital) | 0.55 s | 6,664 B | Rising tone = saved/uploaded |
| UNLOCK | pack_b/unlock.ogg | phaserUp1.ogg (Digital) | 0.50 s | 8,740 B | Rising sweep = opening (see Weak fits) |

## Weak fits (honest notes for the integrator)
- **Pack A · SCAN:** Interface Sounds contains no true beep; its `tick_*` files are ~0.02 s clicks. `bong_001` (0.12 s soft resonant tone) is the closest beep-like, premium-feeling option in-pack. Fallback if it tests poorly on device: reuse Pack B's trimmed `tone1` beep in Pack A too.
- **Pack B · UNLOCK:** `phaserUp1` is a rising sweep that reads “opening”, but it leans sci-fi. More neutral fallback in the same packs: UI Audio `mouserelease1.ogg`.
- **Pack A · PRINT:** `scroll_001` is a 1.0 s paper whoosh — evocative of paper feeding through a printer, and the longest file in either pack (still only 12.6 KB).

---

## Pack C — «واقعية» (1.4-dev.7): REAL recordings, Wikimedia Commons CC0 / Public Domain

Added by owner order («غيّر أصوات التطبيق، ابحث عن أصوات واقعية»). Every file is a REAL
recording (no synthesized tones), verified per-file via the Commons API
(`imageinfo` extmetadata — `LicenseShortName` = CC0 or Public domain, checked 2026-10-30).
Production (ffmpeg, uniform): segment trim → loudnorm (I = −14, TP = −1, LRA = 11 — the
same recipe as packs A/B) → 30–60 ms fade-out → OGG Vorbis mono 44.1 kHz q4.
Shipped as base64 text under `app/sounds-b64/` (UTF-8-only push pipeline — the fonts
route), decoded at Gradle configuration time into a generated `raw/` res dir.

| Event | Output | What it actually is | Source page | Author | License | Trim | Final |
|---|---|---|---|---|---|---|---|
| CLICK | snd_c_click.ogg | Holga 120S camera shutter click (real mechanical click) | https://commons.wikimedia.org/wiki/File:Holga_shuttersound.ogg | Doitashimashite | Public domain | 0.79–1.05 s, 30 ms fade | 0.27 s, 6,419 B |
| ADD_TO_CART | snd_c_add_to_cart.ogg | Softcover books dropped on a floor (soft drop foley) | https://commons.wikimedia.org/wiki/File:Softcover_books_dropped.ogg | stilgar (PDSounds) | Public domain | 0.05–0.55 s, 50 ms fade | 0.50 s, 8,469 B |
| SCAN | snd_c_scan.ogg | Single real supermarket checkout scanner beep (~2.1–2.4 kHz) from a field recording | https://commons.wikimedia.org/wiki/File:Supermarket_prize_scan_packing_bought_stuff_people.ogg | natalie (PDSounds) | Public domain | beep at 20.465–20.785 s, 50 ms fade (faint shop ambience under the beep — it is a field recording) | 0.33 s, 6,856 B |
| PAYMENT | snd_c_payment.ogg | Coins dropped into a metallic moneybox | https://commons.wikimedia.org/wiki/File:Coins_dropped_in_metallic_moneybox.ogg | ezwa (PDSounds) | Public domain | 1.24–1.86 s, 50 ms fade | 0.62 s, 9,918 B |
| SALE_COMPLETE | snd_c_sale_complete.ogg | Real mechanical cash register: keys/drawer + bell (cha-ching) | https://commons.wikimedia.org/wiki/File:Cash_register.ogg | unnamed ("Me") | Public domain (Commons API verified; the file's credit line references SoundBible, which released this recording into the public domain — swap this one file if zero SoundBible lineage is ever preferred) | 0.24–1.80 s, 60 ms fade | 1.56 s, 13,877 B |
| PRINT | snd_c_print.ogg | Star LC-10 dot-matrix printer printing | https://commons.wikimedia.org/wiki/File:Star-LC-10-printer-01.ogg | Priwo | Public domain | 1.72–2.52 s, 60 ms fade | 0.80 s, 9,860 B |
| DELETE | snd_c_delete.ogg | Food-wrapper (foil/plastic) crumpling | https://commons.wikimedia.org/wiki/File:Food_wrapper_crumpling.ogg | stilgar (PDSounds) | Public domain | 2.42–3.30 s, 60 ms fade | 0.88 s, 12,281 B |
| ERROR | snd_c_error.ogg | Real electronic buzzer (Raspberry Pi buzz-wire tutorial), 2.8 kHz low-pass to mute harshness | https://commons.wikimedia.org/wiki/File:Buzzer.wav | David Pride | CC0 | 0.05–0.80 s, 50 ms fade | 0.75 s, 7,153 B |
| UNLOCK | snd_c_unlock.ogg | Rusty metal door clasp/latch worked by hand (slight authentic squeak) | https://commons.wikimedia.org/wiki/File:Rusty_metal_door_clasp_02.ogg | stephan (PDSounds) | Public domain | 12.13–12.63 s, 50 ms fade | 0.50 s, 8,895 B |
| BACKUP_DONE | snd_c_backup_done.ogg | Real bicycle bell strike + decay (Zoom H2 recording) | https://commons.wikimedia.org/wiki/File:Bell-ring.flac | qubodup | CC0 | 0.00–1.15 s, 60 ms fade | 1.15 s, 13,061 B |

Rejected during sourcing: Commons "Buzzer.ogg" for ERROR — its own description admits it is a
vocal imitation looped, not a real buzzer. Kenney "Impact Sounds" (CC0) was held as fallback
and not needed. Originals + full production notes: `~/workspace/projects/codmajec-sounds/pack_c/`.
