<div align="center">

<img src="graphics/icon.webp" width="120" alt="白い熊 電話 icon" />

# 白い熊 電話

**A privacy‑friendly dialer, supercharged for dual‑SIM power users.**

A fork of [Fossify Phone](https://github.com/FossifyOrg/Phone) with **major additions**: a per‑contact default SIM that even **Android Auto** obeys, a call screen on the phone for the calls the car takes over, a caller block you decide the contents of, unknown foreign callers that do not ring and a Spam mark for reported ones, declining a call with a text sent from the SIM that was called, a full black/yellow theming system, swipe‑to‑call per SIM, a richer call log, a one‑zip backup that carries your call history and blocked numbers and cannot lose them on the way back, and a deep hand‑off to our Contacts fork.

Installs **side‑by‑side** with Fossify Phone (app id `shiroikuma.denwa`).

**📥 Latest release: [`1.11.1+2026-11-18.01-51.gb41e524c+141`](https://github.com/ShiroiKuma0/shiroikuma-denwa/releases/latest)** — [all releases & APK downloads »](https://github.com/ShiroiKuma0/shiroikuma-denwa/releases)

</div>

---

## 📶 Per‑contact SIM — even in Android Auto

Give each contact a default SIM and outgoing calls go out on the right one automatically — **including the calls Android Auto places from the car**, which is the one place a per‑contact SIM normally cannot survive.

Android Auto will not dial at all until a **system‑wide** default calling SIM is set: its only way to resolve the SIM would be a prompt on the handset, which it refuses to raise while driving, so the tap dies silently before it ever reaches Telecom. And once that default *is* set, every call it places arrives with that one SIM already attached, decided long before any dialer gets a say.

So this fork takes the `CALL_REDIRECTION` role and swaps the SIM back to the contact's own in the moment before the call goes out — the car obeys the same per‑contact choice the phone does, with no prompt and no stalling. On the phone itself the SIM picker still appears for contacts you haven't given a SIM to, rather than quietly deferring to that new device‑wide default. (You set the per‑contact SIM in our Contacts fork — long‑press a contact → *Set default SIM*.)

---

## 🚗 A call screen on the phone, even when the car owns the call

Plug into Android Auto and Telecom hands the in-call UI to the car. Useful on the head unit — but it leaves the handset with **nothing**: dial from this app and the app disappears, no call screen, no notification, nothing to hang up with short of hunting for the phone icon on the car's screen and tapping through to it.

So this fork puts its own call screen on the phone for the whole of such a call: the contact's photo full width, their name, the number properly formatted, the SIM badge, the running duration, and a hang-up target big enough to hit without looking away from the road. An ongoing notification carries the same hang-up for when something else is in front.

The trick is *when* it decides. An app that waits to find out the car took the call is, by then, a background app — and a background app may start neither a service nor a screen. So the decision is made at the instant of dialling, while the tap is still being handled: the app asks Android Auto whether it is projecting, and commits there and then. If Telecom turns out to hand the call over after all, the screen withdraws by itself.

---

## 🖼️ The caller as a poster

The caller's picture is shown **whole**, without a frame, fading into the black with the name over its lower end.
Unfold the phone and the picture moves to the left, the name and the buttons to the right. Under the name the
screen says **which app the call is in** — its icon and name — and which SIM it came in on. Every button is
labelled; *Answer*, *Decline* and *End* are solid green and red, and a control that is on is filled, so its state
is read at a glance. **On speaker** answers with the loudspeaker already on. A tap answers; the swipe is a setting.

---

## 🪪 The call screen says who is calling — not just their name

A ringing phone gives you a second to decide. Stock spends it on a name and a number, and throws the
rest away: the lookup has already read the whole contact — the company, the job title, the nickname,
the note you left on them — and then keeps four fields of it.

So the caller block is **a list you compose**, not a fixed pair. Tick the fields it shows, drag them
into the order you want them read in, and use the chevrons to put two of them side by side on one
line. Out of the box it shows the name, the number with its type beside it, and then the **company,
the position and your note** — so "an unknown number" is often a company and a job title before you
have decided whether to answer.

The name itself has **four shapes** to choose between — 姓、名 / 名 姓 / 名 姓（大文字）/ 姓（大文字） 名 —
the same four 白い熊 連絡先 offers, so both apps can write a name the same way. A switch puts a
**nickname** in place of whichever shape you picked, for the people you know by one. And every field
carries its **own font, weight, size and colour**, so the thing you actually look at can be the big
one. The car's call screen draws the same block from the same setting.

Empty fields are skipped rather than drawn blank, so the block is as short as the caller is unknown.

---

## 🎨 Granular black & yellow theming

A full theming page where **every item has a colour of its own** — nothing is pinned: each key ring, digit and letter of the dialpad, each ring, label and bar of the call screen, the car call screen, the call notification's buttons, menus, dialogs, switches, toasts and bars, over 170 colours in all, each set in the section of its item and each with a reset, plus “Reset all colours”; **per‑element fonts** (family / weight / size with a live sample); an alpha colour picker; and a **SIM badge palette** — SIM 1 red, SIM 2 blue, the number on them yellow and bold, each settable, and honoured identically in the call log, on the call screen and under a swipe. It seeds to pure black + pure **#FFFF00** yellow — and it reaches the parts a theme usually can't: **every selection toolbar** — the bar, its "1 / N" counter, the back arrow and the text of the menu it opens — **every pop‑up menu** (one black surface with a yellow border, top bar and per‑call "⋮" alike, where every action is a **full‑width outlined pill** with a › when it opens something, and its **icon is coloured by what it does** — call green, message blue, contact cyan, copy orange, settings yellow, block magenta, delete red, each settable), a **yellow frame around every dialog**, which is the only thing giving a dialog an edge against a black screen, and even the **toasts** — the little "Value copied to clipboard" flashes come up black‑on‑yellow instead of the system's white bubble. The page itself follows the same rules: it is a **folding accordion** with an index of chips on top — tap one to jump to its section, long‑press to drag the sections into your own order — every row has an icon, every action is an outlined pill, every explanation sits beneath its setting in dim gold beside a thin dim‑gold line, and the rows are packed tight.

---

## ☎️ A real dial‑pad — and tones the far end actually hears

The keypad is a proper dial‑pad: **round keys ringed in your accent colour**, sized to the dial button and packed into a 3×4 block around the centre column, instead of pill‑shaped cells stretched across the whole screen. Both pads get it — the dialer and the one that slides up mid‑call.

Behind it, the in‑call keys were **not reliably reaching automated menus**. Stock fires a fixed 150 ms tone burst regardless of how long you hold the key, and a second digit pressed too soon gets cut short by the first one's timer — which is exactly how a hotline menu ends up ignoring you. Now the tone lasts **as long as you hold the key**, never less than 250 ms, and digits pressed in quick succession are **queued and sent in full** rather than clobbering each other. The in‑call pad also **beeps** when you press a key, which it never did before.

Codes like `*#*#2432546#*#*` are **fired as codes, not dialled as numbers** — a toast confirms the code went out, and pressing the green button on one can no longer earn you an operator telling you the number does not exist.

---

## 🔎 The keypad filters the calls you're looking at

Press the dial‑pad button on **Recents** and the keypad rises over the call log rather than taking you to another screen — the calls stay where they are and **narrow as you type**. Matching calls come first; under a heading below them, the **contacts who match but have never called you**, so a number you have dialled before and a number you have never dialled are one gesture apart. Tap either to call it.

When the pad is in the way, **pull it down**. It folds to a single dial line at the bottom — your number, a backspace, a call button and the toggle — and **keeps filtering** from there, with the entire screen above it for results. The call button stays on the line, so a number typed there can be dialled without bringing the pad back. Pull up on the line, or tap it, and the keypad returns.

---

## 🔕 Let it ring — quietly

Not every call you want to take is one you want to hear. A **Silence** button sits on the incoming‑call screen, above Decline and Accept: it stops the ringtone and the vibration while the call **keeps ringing for the caller**, so you can still pick it up a moment later, or let it go to voicemail without ever declining it. Either **volume key** does the same thing, and the volume you were ringing at is put back afterwards — you asked for quiet, not for a quieter phone from now on.

---

## 💬 Can't talk? Decline with a text — from the SIM they called

A **Message** button sits beside *Silence* on the incoming‑call screen, and on the
ringing notification too. One tap **silences the ringing at once** and opens your replies: the
caller's own first, under "For <name>", then the general ones, and a box at the bottom for writing
something new. Pick one, or type and send, and the call is declined and the caller gets the text.

It comes **from the SIM they dialled**. On a dual‑SIM phone the reply to a call on your work number
must not arrive from your private one, so the message goes out through that call's own SIM and
never the default — and if that SIM cannot be worked out, Android's own reply‑by‑SMS sends it,
which knows the call's SIM too. A text the network refuses is reported, not silently lost.

A message you typed on the spot can be **kept** afterwards — for everyone, or only for that caller.
Both lists are edited in a **Call decline messages** section of the 白い熊 UI page, and a call‑log
entry's *Decline messages* action opens that caller's own list directly. It starts with four
English replies and goes along with the rest of the settings in the backup zip. Change your mind
before choosing and the call simply keeps ringing — silently.

---

## 🛑 Block a nuisance caller in one tap

Declining a nuisance call leaves the number free to ring again a minute later, and blocking it used
to mean letting the call ring out, opening Recents, long‑pressing the entry and picking *Block
number*. A **Block** button now sits in the same row on the incoming‑call screen: one tap hangs up
**and** adds the caller to the blocked list.

It is a red ring at the far end of the small buttons, away from *Decline*. An **undo bar** follows for six
seconds in case it was tapped by mistake, and the
button quietly disappears for callers who withhold their number, since there is nothing to block.

---

## 🌍 Strangers from abroad do not ring

A call from a foreign number that is **not in your contacts** neither rings nor vibrates, and the call screen stays away. The notification tells you, and the call waits in the history with its **flag and country**. Your contacts always ring, wherever they call from, and you can let single countries ring as usual.

Any other stranger is looked up **while the phone rings**: tellows.cz and PhoneBlock are asked, and a reported caller gets a red **Spam** mark with the number of reports. No mark only means that nothing is known — the app never claims that a caller is safe. The number is sent to those two sites for it, and this lookup is the only thing the app uses the internet for. Both features are on by default and each has its switch.

---

## ↔️ Swipe to call on the right SIM

Swipe a recent call **left for SIM 1, right for SIM 2**. The row sweeps out in one motion at your finger's speed, trailing your SIM colour to the end of the line, and the call is placed the moment it gets there. A short drag or a quick flick is enough. The row then stays filled with that colour, reading **Dialing…**, until the call screen is in front — so the second or two the system takes to set up the call never looks as if nothing happened.

---

## 🤝 Three apps, one bottom bar

This dialer, our Contacts fork (白い熊 連絡先) and our SIP dialer (白い熊 臨電話) draw **the same bar in the same order — Favourites, Contacts, 電話, 臨電話** — so SIM calls and SIP calls are two tabs of one thing. 電話 is this app's call log; Favourites and Contacts open 連絡先 on the matching tab; 臨電話 opens the SIP call history, and is only drawn when 臨電話 is installed. Neither app closes the other, so after the first trip they sit warm side by side and a tap swaps them instantly, with no launch animation to sit through. (Requires 白い熊 連絡先 1.6.0+123 or newer.)

The bar is drawn as **card‑folder tabs**: one bold yellow line runs along its top and dives around the tab you are on, the others sit thinner and fainter behind it, and the tabs share the full width of the screen, folded or unfolded.

**A contact's calls, on the contact.** 連絡先's contact screen lists that contact's latest calls drawn exactly like this call log — your colours, fonts, SIM badges and time formats, read live from the dialer — and its **電話で全履歴 ›** opens Recents here narrowed to every number that contact has, with a banner to clear it.

**Private contacts stay private — and still have names here.** A contact kept in 連絡先's own storage ("Phone storage (not visible by other apps)") is hidden from every other app on the phone, yet this dialer reads it straight from 連絡先 and names the caller on the call screen, in the call log, in search and in speed dial. Mark one "visible to other apps" in 連絡先 and the system copy it makes is folded away here, so nobody is listed twice.

---

## 🕓 A richer call log

**Three lines per call**: the name; the number with the contact's label for it; then the SIM badge, the arrow, the time, the duration and the country. The arrow and the time share one colour that says how the call went — yellow for a call you placed and that was answered, blue for one that was not, red for one you missed. On the number's line sit three actions: **call back on the SIM that call used**, **a message** (opens 白い熊 メッセージ on that number), and the row's menu. The picture fills the row's height, and a tap on the row shows **that contact's whole history, across all of their numbers**. Day headers with an underline, configurable thin‑call / thick‑day dividers, Japanese **kanji time & duration formats**, optional **和暦 (imperial‑era) dates**, a themeable date header, a custom icon for unknown callers, **every call on its own row with its exact time** (no "(2)" counter hiding when the others came — grouping is a switch away if you want it back), and tap‑to‑filter a single contact's recent calls — plus missed‑call notifications with your chosen time format. **Edit contact** sits in both of a row's menus, so a number you noted down wrong is corrected from the call it came in on rather than hunted for in another app.

---

## 🧾 A call remembers the SIM it was made with

The system call log only knows *which slot* a call used. Swap the card in that slot and the old card's whole history silently becomes the new card's; recolour SIM 1 and last year's calls change colour with it; take the cards out and the badges are gone.

Here every call is **stamped when it is made** — the SIM's own number and operator, the badge exactly as it looked, and what only the in‑call service ever sees: how the call ended, how long it rang, VoLTE or Wi‑Fi calling, roaming, the audio route, the signal. **Tap the SIM badge** on any row and a card‑shaped badge opens with all of it. The stamps travel inside the backup, and the sister apps read them, so a call looks the same everywhere, forever.

---

## 💾 Back up everything in one zip — and restore just the parts you want

An **Export / Import** page at the top of the UI screen writes everything the app is set to *and everything it holds* — behaviour, speed dial, the per‑contact SIM choices, your **call history**, your **blocked numbers**, and the whole black/yellow theme with your imported fonts — into a single dated `.zip`. Tick only what you want on the way back in: each category, and its sub‑parts, restore independently, and a backup taken by an older build still restores into a newer one.

The call log is dumped as it really is, not as the Recents list shows it — which matters more than it sounds, because that list **hides calls from blocked numbers**, and a backup built on it would quietly lose exactly the calls from the people you blocked. Restoring deduplicates on the call's own timestamp, so putting a backup back onto a phone that still has part of its log adds what is missing instead of doubling everything, and restored calls arrive already read rather than as a few hundred fresh missed‑call notifications.

Pick a backup directory once and the page tells you, every time you open it, when this app was last saved. And if the blocked numbers cannot be read at the moment you export — they need the dialer role — the export **fails and says so** instead of writing a perfectly good‑looking archive with an empty list inside it.

---

## 📂 Our own file dialog and share dialog — everywhere

Backups, call histories, blocked numbers, fonts and diagnostics are saved and opened in **our own file dialog**, never in Android's picker: real paths, all storages, the directories used last, five ways to show the list, and a **search** by name, tags or regular expression through everything below.

What is shared goes through **our own share dialog**, never the system's sheet: one pill for each app, in your order, with direct targets in the sister apps. Every pill can have its own name, icon and colours. Both dialogs are the same in every sister app built on our Commons.

---

## 🤖 One command backs up every 白い熊 app

The dialer answers the family's **保存復元** automation contract, so 白い熊 自由作業盤 can back it up headlessly alongside every sister app in a single run — no screens, no taps. It reports real progress counts while it works and replies with the exact path and size it wrote. **It is on out of the box and there is nothing to paste**: the authorization token is now an extra you can switch on, not the gate, because a pasted secret cannot survive the wipe this feature exists to recover from.

It also **names the items it can save and says which should start ticked**, so the picker you see is the app's own answer rather than a guess — and a run in progress can be **stopped from outside**: the cancel unwinds the export at the next safe boundary and deletes what it had written, leaving your backup directory exactly as it found it.

---

## 🔐 Restored with its data onto a clean phone

Beyond exporting itself, the dialer opens a **data door** that 白い熊 応用管理 can drive to back the app up *with its data* and put it back on a wiped phone — the case a settings export alone never covered.

It is deliberately not another broadcast, because **a broadcast cannot tell you who sent it** and the caller is the one naming where the backup goes. The door identifies its caller three ways — the exact package name, the uid the kernel reports for it, and a **pinned signing certificate** — and a package-name prefix is explicitly not enough, since any sideloaded app may name itself whatever it likes. Restoring is available **only** through that door, never over the open broadcast surface, because an import overwrites what the app knows.

The backup itself travels through a **file descriptor the caller opens**, never a path: your archive is encrypted and checksummed file by file, and anything written into it from the outside would sit in plaintext and unverified inside an otherwise sealed backup.

---

## 🛟 A restore can be late — it cannot be lost

Your **blocked numbers are irreplaceable**. There is no second copy of that list anywhere and no way to rebuild it, and the whole point of restoring onto a new phone is that the nuisance callers do not simply start getting through again.

But Android only lets the **default dialer** write to the blocked‑numbers list — and on a phone that has just been wiped, nothing is the default dialer yet at the moment your backup arrives. The two obvious ways to handle that both lose the list: fail the whole restore, or skip the numbers and report success over nothing.

So this fork does neither. A restore that cannot apply something **yet** keeps it. The data is written to the app's private storage the instant it arrives, reported as **HELD** rather than restored, and put in the moment it becomes possible — retried every time you open the app, and immediately when you grant the dialer role. Until the last held number is in, opening the app raises a **red‑framed warning that cannot be dismissed away**, naming exactly what is still waiting and how many, with the button that unblocks it right there.

The same holds for the call history, which needs call‑log access for the same reason. Restore first and set things up afterwards, or the other way round — the order stops mattering.

---

## Built on Fossify Phone

A fork of [Fossify Phone](https://github.com/FossifyOrg/Phone) (app id `shiroikuma.denwa`, so it coexists with the official build). Fossify Phone is a privacy‑focused, open‑source dialer free of ads and trackers — all upstream work and its mission belong to the Fossify team. The code remains under the **GNU GPL v3.0**.

It builds against a lightly‑patched [Fossify Commons](https://github.com/ShiroiKuma0/shiroikuma-commons) (anti‑tamper checks removed so custom‑signed builds run, plus fork‑package fixes and the black/yellow toolbar, menus & toasts).

## Building

```bash
git clone https://github.com/ShiroiKuma0/shiroikuma-denwa.git
cd shiroikuma-denwa
./gradlew assembleFossRelease   # a signed release needs keystore.properties
```

Builds resolve our patched Commons from `mavenLocal()` — see this repo's `CLAUDE.md` and the [commons fork](https://github.com/ShiroiKuma0/shiroikuma-commons) for publishing it.
