# MobilePCFileManager

Windows PC and Android phone file manager connected over home Wi-Fi and Tailscale.

## Current implementation

This is a standalone project. PCtoPC was provided as a networking reference only; this project does not depend on it.

The project has a Windows file server, a browser client, and a native Android client. It lists all mounted drives and folders available to the signed-in Windows user; Windows access checks remain in force. The Android client tries the local Wi-Fi address first and falls back to Tailscale. It supports browsing, opening files through Android's app chooser, opening an explicitly selected item on the PC, creating folders, renaming, moving files, confirmed PC shutdown, and local or WAN Wake-on-LAN.

## Security model

- The server runs as the current Windows user and does not elevate itself.
- Paths are checked against mounted drives; directory enumeration is non-recursive.
- The server requires a random access token and rejects clients outside private LAN and Tailscale IPv4 ranges.
- Configure Windows Firewall to allow the server only on the home Private profile and the Tailscale interface. Do not create an inbound router port-forward for the file server.
- The Android APK uses HTTP for the local Wi-Fi address. Use it only on a trusted home Wi-Fi; remote file traffic over Tailscale is encrypted by Tailscale.
- Wake-on-LAN is an unauthenticated UDP magic packet. Outside-home wake sends directly to the configured DDNS/IPv4 host and forwarded UDP port; it does not tunnel WoL through Tailscale.

## Project layout

- `src/MobilePCFileManager.Server` — Windows ASP.NET Core Agent and mobile browser interface.
- `android` — Native Android client. GitHub Actions builds a debug APK artifact when Android project files change.
- `docs` — setup and protocol notes.
