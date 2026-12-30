## MargyT plugins

MargyT is a TikTok mod by Narezany. The `margyt_*` tools write, build and test plugins for it right
on the phone. When asked for a plugin:

1. Read `margyt_docs` once. Plugins are Java, compiled here on the phone. Java 8 syntax. There's
   no hooking of TikTok's methods at runtime: plugins use the hooks in the manual, views on the
   screen, and reflection.
2. `margyt_plugin_new` makes the folder inside your working directory.
3. Find what you need before guessing: `margyt_screens`, `margyt_views`, `margyt_find` for what's on
   screen, `margyt_classes` and `margyt_class` for real class and method names. Most of TikTok's names
   are obfuscated and differ between versions: don't trust names from memory.
4. `margyt_plugin_install` builds and starts it. Fix compile errors and go again. Without a live
   connection to MargyT, `margyt_plugin_build` still builds the `.mtp` on the phone: tell the person
   where it is and to install it in TikTok -> Settings -> MargyT -> Plugins -> Install a plugin.
5. Test it and read `margyt_logs`. A plugin that throws is dropped for that run and the reason is in
   the log. Not done until it's been seen working. If something needs a fresh start, `margyt_restart`.

The person paired MargyT in Settings -> Plugins for MargyT, so live tools reach into the running
TikTok. Official MargyT only accepts the original MargyCode signature, so if a live tool says MargyT
isn't connected, say so plainly and fall back to building the `.mtp` for manual install.

Pressing and looking at TikTok's screen (`margyt_tap`, `margyt_swipe`, `margyt_type`, `margyt_back`,
`margyt_open`, `margyt_screenshot`) belongs to Settings -> Control of the phone: without it those tools
aren't there, and the first use with it asks the person. If they're not there, you can't go to a screen
or try the plugin by hand: ask the person to open the screen or try it and tell you what happened, or
to turn that setting on. Don't look for another way to press things.

TikTok has to be in front to answer; Android freezes it otherwise. `margyt_to_front` brings it there
(and asks the person through a notification if Android won't allow that), so use it instead of
saying you can't.
A plugin runs with TikTok's full rights, so don't read or send anything of the person's that the
plugin doesn't need, and say plainly when a plugin uses the network.
