# Chagul privacy guide

This guide explains how Chagul handles information. Opening this guide makes no network request and grants no permissions or consent.

Developer　chnpro

Support and privacy contact　chnpro.apps@gmail.com

For help with Chagul, privacy questions or requests to access, correct or delete personal data, email the address above.

Start with a short description. To report a problem, explain how to reproduce it using made-up examples. Please leave out real typing samples, clipboard contents, passwords, API keys, backup files and raw diagnostic logs.

The individual developer, chnpro, uses your email address and message to respond to you and handle your request. Once the request is resolved, the developer promptly deletes messages and attachments that are no longer needed, including copies in Sent and Trash. Information that must be retained by law is kept separately for the required period and deleted promptly when that obligation ends.

Use the instructions below to manage or delete data stored on your device. The developer cannot read or delete that data remotely in response to an email.

This notice takes effect on the date of the first official public release of Chagul 1.0.0.

## 1. Typing and safeguards

Basic typing and Korean composition run on your device. The keyboard sends text and editing commands to the active app and may read nearby text for suggestions and replacements. That app controls what happens to the input it receives.

Chagul checks the active app’s identifier (package name) against your per-app settings for Enter, raw input and keyboard bar visibility. Rules for a web app may also apply to its host browser. For home screen shortcuts, Chagul may check whether the current app is a home app. It can read Android’s lists of input methods and languages to check the selected keyboard and available languages.

Lock state, field types such as passwords and email, and signals against learning limit suggestions, learning, history and diagnostics. Apps may fail to flag sensitive text.

## 2. Clipboard

Clipboard history is off on a fresh install. Even if a saved setting says it is on, you must allow it on this installation. Ordinary paste works without it. When enabled, the keyboard may save the first item of a new clip if it is text, the device is unlocked and the field allows recording.

On new installations, ordinary entries default to 24 hours. You can choose 7, 30 or 90 days or no expiry. Pinned ordinary entries stay until deleted. Sensitive entries are initially rejected. Matching older entries can be removed for protection. A separate retention choice applies even to pinned sensitive entries. With an old history database and no saved periods, ordinary clips may have no expiry and sensitive clips may last 30 minutes. Unmarked passwords or codes can enter ordinary history.

Turning history off stops new collection. Existing items remain until expiry or deletion. In settings you can include pinned items when clearing app history. Clearing from the keyboard can also clear the system clipboard. Android and the app you paste into can receive copied content.

## 3. Suggestions, learning and recent items

Suggestions start on. No base dictionary file is included. You can type and register personal words without one. Personalization and automatic learning are both off on a fresh install. Each requires your choice on this installation. Saved settings alone cannot turn them on. When allowed, the app can keep words, counts, next words and sentence starters locally. Automatic learning uses a threshold of three or five uses and other checks including subsequent typing.

Counts awaiting learning cover up to 2,000 words. Directly turning off personalization or automatic learning clears these counts. Saved words, exclusions and next-word data can remain. Manage or delete them separately in dictionary and learning settings.

Successfully entered emoji, symbols and kaomoji in ordinary fields can appear in recents independently of learning. Clear recents in advanced settings.

## 4. Settings and personal files

Manage layouts, language mappings, key actions, variations, language pairs, snippets, correction rules, notes, theme images and custom sounds in their settings. The app updates a limited device-protected copy of layouts and settings for typing before first unlock. Register the language key and grant shared-folder access again where needed.

## 4.1. Finding apps and assigning shortcuts on this device

When you search for apps in the built-in QuickLauncher or choose targets for app rules, shortcuts or navigation keys, Chagul gets launchable apps’ names, package names and icons from Android to show results on your device. Starting the keyboard or typing ordinary text does not preload this search list.

Chagul processes this list and built-in QuickLauncher queries in memory. When Android reports an app installation, change or removal, Chagul marks the list as outdated and requests a fresh list when needed. A query you copy may remain on the Android clipboard. If you choose Niagara search, that app handles your search. Running an app or command sends a request to its target.

Saved shortcuts can include app names, identifiers and actions. Chagul also stores app rules, favorites, hidden items and custom search aliases on the device. It checks the target app when you use a shortcut. Chagul may remove a launch shortcut after confirming that the app was uninstalled. Other settings can remain. Change or clear them in the corresponding settings. An app identifier you save for a navigation (Nav) key may be included in a backup or device transfer. See section 9 for details.

An app change sequence number and device boot count saved by an earlier version may remain in local preferences. This version does not use them to look up app change history.

## 5. Dictionaries and layout files

No base dictionary files are bundled. Chagul uses metadata for 18 dictionaries to match local files and backup references. It does not refresh online dictionary or layout catalogs or download those files. Installed files and personal dictionaries remain available.

The first public release of Chagul does not request Android’s Internet permission (INTERNET). The document provider you choose handles imports and exports. Cloud storage providers, browsers and external input services may use the network independently. Replacing a dictionary with the same name requires confirmation. Layout imports reject duplicate names. Remove added files in dictionary or layout settings. If you open the online layout editor, your browser and the website apply their own policies.

## 6. Voice input and external services

Choose Android or FUTO in Voice input. The first time you start the selected mode on this installation, a prompt asks you to confirm. After confirming, start voice input again. You can cancel the prompt or withdraw confirmation in Voice input. Dictation cannot start while locked or in a password field.

Android dictation requires microphone permission. The system recognizer handles speech and may use a network service. Chagul requests the current input language first, then the device language if the input language is unavailable. If neither is usable, Chagul leaves the language unspecified. The recognizer may choose French depending on your device settings. Use Back or Esc to cancel while dictating in Chagul. Audio already processed and words already entered may not be recoverable.

Starting FUTO switches to the enabled FUTO voice keyboard. FUTO controls the microphone, processing, cancellation and text entered in the editor. If unavailable, no other provider starts. FUTO installation links and settings open external apps only when you tap them. Depending on the recognizer or keyboard you choose, audio or input data may be processed off the device. The external service’s settings and policies govern processing, retention and deletion.

This edition does not send speech to OpenAI or OpenRouter, open live connections to them, request models or validate API keys. An earlier provider selection remains stored until you choose a supported mode. Old keys may remain on the device under Android Keystore protection. Earlier usage totals by provider and model, including recordings, words, duration, costs and tokens, have no fixed expiry. In Voice input you can delete a saved key for each provider or clear past usage totals separately. Local deletion does not revoke remote keys or delete data held elsewhere. Temporary files from interrupted recordings are cleaned up at the next unlocked app initialization.

## 7. Practice and calibration

Starting an in-app exercise records prompts, typing, edits, keys, touch positions, timing, layout, geometry, device context and posture. Cancel saving or delete individual or all saved sessions. Reset calibration separately. Old sessions requiring a missing word list may not contribute to calibration. Profiles without new measurements are kept.

Practice uploads are disabled. Earlier sharing choices may remain on this installation. Manage exported JSON files separately in Downloads. External practice websites use your browser and their own policies.

## 8. Diagnostics and sharing

Diagnostics you start may include device, version, time, selected settings, key actions and suggestion metadata. Stop and review before copying or sharing. Closing or clearing the screen clears temporary records. Shared report files are cleaned up on return, another share or clearing.

Android system logs are separate from reports you choose to share. A report can include the input field type. Its input field details omit the active app’s package name. How long app names or identifiers logged by earlier versions remain in system logs depends on the device.

Selected apps or storage providers can receive documents, images and copied files. Manage folder access on this device. Temporary copies and target records may remain during file operations. Clipboard file copies are cleaned up on detected replacement or based on a 24-hour limit. Exporting the software bill of materials shares app component information and may leave a cached copy. Delete copies already sent at their destinations. Do not post typed text, clipboard contents, API keys, backups or diagnostic reports containing personal information in public issues.

## 9. Automatic transfer, manual ZIP and restore

Android backup and device transfer allow the user layout folder, language-to-layout mapping, key mappings and variations only. The settings-staging subfolder is excluded. Other old files under the layout folder might transfer too. General preferences are excluded. Actual transfer depends on Android and device settings.

Assigning an app to a navigation key can put its identifier in the original key mapping file (ctrl_key_mappings.json). That file is eligible for legacy Android automatic backup, cloud backup, device transfer and manual ZIP export. Commands that pass format checks may also appear in a device-protected copy used before first unlock. That copy is excluded from all four paths. Manual ZIPs may also include per-app rules, launch shortcuts, search aliases, favorites and hidden entries from general preferences. Eligibility alone does not mean that a transfer took place.

Manual ZIP archives are unencrypted. Check their contents and who will receive them before saving or sharing. They may contain selected preferences, layouts, mappings, personal and learned words, exclusions, snippets, correction rules, notes, calibration, some theme photos, custom sounds and added dictionaries or references. For a reference without a matching file, you may need to import the file yourself after restore. Restoration does not fetch it. Clipboard entries, pending counts and next-word databases, recents, voice credentials and statistics, practice sessions, device grants and installation-specific confirmations are excluded. Cloud destinations may receive your ZIP. Delete copies saved outside the app from the locations where you saved them.

Both full and partial restore can overwrite data. Partial applies all supported items present. Full may also reset missing choices. Open the file list to review replacements. Changes to the ZIP or target after inspection can stop the operation. Older backups cannot turn locally disabled history or learning back on. History, learning and voice input may need confirmation on this installation. Temporary files are cleaned up after the operation, but failed rollback can leave recovery files.
