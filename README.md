# ZeroArtemis

The Android side of [ZeroApollo](https://github.com/zerphyrz/ZeroApollo): plays the games of your PC on a phone or tablet, without internet.

* Finds the PC by itself, on the same Wi-Fi and on the hotspot of the device
* Reconnects by itself when the Wi-Fi drops
* Adapts its audio buffer to the network, so loud games on busy Wi-Fi neither crackle nor lag
* Streams in the resolution of the display from the start
* Dark interface, made for touch and gamepads

ZeroArtemis is a fork of [Artemis](https://github.com/ClassicOldSong/moonlight-android) by ClassicOldSong, which is a fork of
[Moonlight](https://github.com/moonlight-stream/moonlight-android). It is free software under the GPL version 3.

To build a signed APK, set `ZEROARTEMIS_KEYSTORE` and `ZEROARTEMIS_KEYSTORE_PASSWORD` (key alias `zeroartemis`) and run
`./gradlew assembleNonRoot_gameRelease`.

# Inherited from Artemis

1. Custom virtual buttons with import and export support.
2. [Custom resolutions](https://github.com/moonlight-stream/moonlight-android/pull/1349).
3. Custom bitrates.
4. [Multiple mouse mode switching](https://github.com/moonlight-stream/moonlight-android/pull/1304) (normal mouse, [multi-touch](https://github.com/moonlight-stream/moonlight-android/pull/1364), touchpad, disabled, local cursor mode).
5. Optimized virtual gamepad skins and free joystick.
6. External monitor mode.
7. Joycon D-pad support.
8. Simplified performance information display.
9. [Game back menu](https://github.com/moonlight-stream/moonlight-android/pull/1171).
10. Custom shortcut commands.
11. Easy soft keyboard switching.
12. Portrait mode.
13. Display on top mode, useful for foldable phones.
14. [Virtual touchpad space and sensitivity adjustment](https://github.com/moonlight-stream/moonlight-android/issues/1348#issuecomment-2236344729) for playing right-click view games, such as Warcraft.
15. Force use device's own vibration motor (in case your gamepad's vibration is not effective).
16. Gamepad debugging page to view gamepad vibration and gyroscope information, as well as Android kernel version information.
17. Trackpad tap/scrolling support
18. Natural track pad mode with touch screen
19. Non-QWERTY keyboard layout support
20. Quick Meta key with physical BACK button
21. Frame rate lock fix for some devices
22. Video scale mode: Fit/Fill/Stretch
23. View pan/zoom support
24. Rotate screen in-game
25. Add option to quit app directly
26. Samsung DeX scrolling support
27. Proper click/scroll/right-click for trackpad on generic Android tablet when using local cursor
28. Virtual Display integration with [Apollo](https://github.com/ClassicOldSong/Apollo)
29. Server Command integration with [Apollo](https://github.com/ClassicOldSong/Apollo)
30. Clipboard sync (requires Apollo)

