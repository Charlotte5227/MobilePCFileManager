# MobilePCFileManager

Windows PC and Android phone file manager connected over the home Wi-Fi or Tailscale.

## First implementation

The repository is being built as a standalone project. PCtoPC was provided as a networking reference only; this project does not depend on it.

The first milestone is a Windows file server with a phone-friendly web client. It lists all mounted drives and folders available to the signed-in Windows user. Windows access checks remain in force. On the phone, use the local Wi-Fi address first and keep the Tailscale address as a fallback for use away from home. The web client supports browsing, opening supported files on the phone, opening an explicitly selected item on the PC, creating folders, renaming, moving files, and confirmed PC shutdown.

## Security model

- The server runs as the current Windows user and does not elevate itself.
- Paths are checked against mounted drives; directory enumeration is non-recursive.
- The server requires a random access token and rejects clients outside private LAN and Tailscale IPv4 ranges.
- Configure Windows Firewall to allow the server only on the home Private profile and the Tailscale interface. Do not create a Public profile or router port-forward rule.
- A native Android client and encrypted local Wi-Fi transport are planned before treating this prototype as suitable for sensitive files.
- Remote power-on requires an Android-native WoL sender or an always-on relay; it is not yet included in this web prototype.

## Project layout

- `src/MobilePCFileManager.Server` — Windows ASP.NET Core agent and mobile web interface.
- `docs` — installation and protocol notes.

