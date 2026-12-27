# Overlay Studio

Overlay Studio is a user-started Android floating toolbox. It includes a counter, a stopwatch and a local command manager.

## Features

- Floating toolbox that can be moved around the screen.
- Collapse and expand controls.
- Saved screen position and expanded/collapsed state.
- Counter value saved locally.
- Stopwatch with hours, minutes and seconds. It pauses when the service is closed and restores its elapsed time when reopened.
- Up to 30 saved JavaScript commands.
- Independent ON/OFF state for each command.
- Script editor with isolated preview.
- Custom floating buttons created by scripts.
- Per-command script errors disable only the failing command.
- User-authorized screen capture with a persistent Stop notification.
- Local low-resolution screen sampling with separate capture profiles for Geometry Dash, Brawl Stars and Wild Rift.
- Screen orientation changes are handled by resizing the capture display.

## Creating a command

1. Open Overlay Studio and tap Add command.
2. Give the command a name.
3. Paste or write JavaScript.
4. Tap Test code to preview the command without changing the real overlay.
5. Tap Save command.
6. Turn its switch ON in the command list.

Use onEnable() for setup and onDisable() for cleanup. Put command actions inside these functions rather than at the top level.

Example:

    function onEnable() {
        overlay.setText("My command is ON");
        overlay.setColor("#263F70");
        overlay.setOpacity(0.9);

        overlay.addButton("Say hello", function() {
            overlay.toast("Hello from Overlay Studio!");
        });
    }

    function onDisable() {
        overlay.reset();
    }

## Script API

- overlay.toast("Message"): display a short message.
- overlay.setText("Text"): change the toolbox status line.
- overlay.setColor("#263F70"): change the toolbox background. Use #RRGGBB or #AARRGGBB.
- overlay.setOpacity(0.8): set the toolbox opacity from 0.15 to 1.0.
- overlay.addButton("Label", function() { ... }): add a clickable floating button.
- overlay.clearButtons(): remove buttons created by that command.
- overlay.reset(): reset that command's text, colour, opacity and buttons.

The JavaScript API is intentionally limited. Scripts cannot access Android classes, files, the network or other apps, and they cannot control or click other apps.

## Limits and command priority

- Maximum 30 saved commands.
- Maximum 30,000 characters per script.
- Each script action has a 300 ms execution limit.
- Maximum 8 buttons per command and 16 visible custom buttons in total.
- Commands are applied in saved order. For shared style settings, the last enabled command that sets a value wins. Buttons from enabled commands are combined.
- Turning a command OFF removes its buttons and effects. Its onDisable() function can also perform cleanup.

## Build and test

The GitHub Actions workflow runs the local JVM unit tests before building the debug APK.

Local tasks:

    gradle --no-daemon :app:testDebugUnitTest
    gradle --no-daemon :app:assembleDebug

Automated tests cover JavaScript validation, lifecycle hooks, persistent callback state, disabled callbacks, sandbox visibility, opacity limits, colour validation, preview isolation and the execution timeout.

The unit tests do not replace testing the actual floating window, permission flow and Android foreground-service lifecycle on a physical device.

## Screen Analyzer

Open **Screen Analyzer** from the main screen, choose a game profile and tap **Start screen analysis**. Android displays a consent screen for every session. Stop capture from the app or the persistent notification.

The initial capture foundation samples frames locally in memory. It does not save screenshots, upload screen contents, capture microphone audio or send game input. Geometry Dash currently uses a higher sampling rate and wider frame sample than the MOBA profiles. The current frame metrics are capture diagnostics, not obstacle recognition or tactical recommendations.

Game-specific analysis is a separate development stage:
- Geometry Dash: detect obstacles and estimate upcoming tap windows, then visualize those estimates as a scrolling timing lane. It cannot guarantee full level coverage from screenshots alone; custom levels need to be analyzed while they are played or supplied as level data.
- Brawl Stars: recognize arena layout, player and opponent locations, and tactical zones.
- Wild Rift: inspect the minimap, visible player/enemy markers and objective-state cues.

Screen capture requires the Android media-projection foreground service permission and explicit user consent for each session. The notification provides a Stop action. Overlay permission is separate and is needed only to display the floating analysis status over the game.


### Official level object classification

After import, Overlay Studio classifies known object IDs as spikes, saws, jump orbs, automatic pads, gravity/mode/size portals, speed portals, coins, solid blocks, pit markers or decoration. Unknown IDs stay explicitly unclassified. Objects are sorted by X coordinate and each level stores a guide-relevant event sequence. This sequence is an object map, not a finished click-timing solution.

Object categories are based on the RobTop Geometry Dash web-build object table as catalogued in Fleming Dash's object reference:
https://github.com/TitusFleming/tito-personal-website/blob/0b47485ea79934515703eb785cb633aaecabb3e4/app/projects/fleming-dash/levels/gd-objects.json

The importer restores the documented 13-character GZIP/Base64 prefix H4sIAAAAAAAAC.
