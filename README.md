# Tales of Maj'Eyal Android Port

Unofficial Android build and touch-control port for Tales of Maj'Eyal (T-Engine 4).

> [!WARNING]
> Please wait **10-20 seconds** for the game to fully load when entering the main menu.  
> *Note: I currently don't know how to fix this issue yet.*
>
> <table>
>   <tr>
>     <td align="center" width="42%">
>       <img width="2400" height="1080" alt="image" src="https://github.com/user-attachments/assets/ae1e6b85-8d23-4bec-8611-377b43174676" />
>     </td>
>     <td align="center" width="16%">
>       <b>10–20s</b><br />
>       &#8594;
>     </td>
>     <td align="center" width="42%">
>       <img width="2400" height="1080" alt="image" src="https://github.com/user-attachments/assets/eedcdffa-2911-4547-9cee-1b900e6d3850" />
>     </td>
>   </tr>
> </table>

Upstream: https://te4.org/download

<table>
  <tr>
    <td width="33.33%">
      <img src="https://github.com/user-attachments/assets/899df79c-0641-4709-8251-75a1c4865cbf" alt="Screenshot 1" />
    </td>
    <td width="33.33%">
      <img src="https://github.com/user-attachments/assets/04601cb6-f765-4ad6-807e-819ded627e55" alt="Screenshot 2" />
    </td>
    <td width="33.33%">
      <img src="https://github.com/user-attachments/assets/4f731213-f625-4d9c-a811-0cfc2ecb48b5" alt="Screenshot 3" />
    </td>
  </tr>
</table>

## Installing

> Download the latest build here: <a href="https://github.com/tranducvuong03/tome-android-port/releases/tag/1.7.6">Release</a>

## Controls

| Control | Effect |
|---|---|
| 8-direction pad | Move in the selected direction; diagonal directions use the numpad movement keys. Hold to repeat. |
| `↵` at the center of the pad | Send Enter to confirm in menus. Change levels while standing on stairs. |
| Hold the pad's center for half a second, then drag | Reposition the pad. Release to save its position for future launches. |
| `PAD` | Show or hide the eight-way pad; the visibility choice is saved. |
| `TOOLS` | Expand or collapse the `BAR`, `PAD`, `MOUSE`, and keyboard controls. The menu is collapsed by default. |
| Tap `⌨`| Open the saved keyboard: the Android phone keyboard or the built-in PC keyboard. |
| Hold `⌨`| Choose the phone or PC keyboard. The choice is saved until changed. |
| `ESC`, `TAB`, `g`, `i`, `p`, `r`, `PGUP`, `PGDN` | Send the corresponding game key. |
| `CTRL`, `SHIFT` | Toggle the modifier for on-screen key presses; tap again to turn it off. |
| `LEFT`, `RIGHT` | Send separate left- and right-mouse clicks at the current game cursor position. |
| `MOUSE` | Show or hide both mouse buttons together. |
| Hold a fixed key without dragging | Show its assigned game action; fixed keys cannot be deleted. |
| Shortcut bar | Shows up to 8 game keys at a time; swipe left or right to reach the rest. It is restored after a game reload or when returning from multitasking. |
| `BAR` | Show or hide the shortcut bar. |
| `SAVE` | Open the save folder options; shown only in the main menu. |
| `ADDONS` | Open the add-ons folder/import options; shown only in the main menu. |
| Hold a built-in key on the shortcut bar, then drag | Reposition the shortcut bar. Release to save its position for future launches. |
| Hold `TOOLS`, then drag | Reposition the control toolbar. Release to save its position for future launches. |
| Hold either mouse button, then drag | Reposition both mouse buttons together. Release to save their position for future launches. |
| `+` | Type and save a one-character shortcut using the on-screen keyboard. Saved shortcuts persist between launches. |
| Hold a custom shortcut | Show its action from the game's Key bindings; use **Delete shortcut** in the dialog to remove it. |

## Add-ons

1. **Setup:** Select `Download/Tales of Maj'Eyal` (or any folder) on first launch, or later via the **ADDONS** menu. The app will create an `addons` subfolder inside.
2. **Install:** Put `.teaa` or `.teaac` files into `Download/Tales of Maj'Eyal/addons` (or folder you choose with `addons` inside), open game → tap **ADDONS** → **Import Add-ons**, and restart the game.

## Game Saves

1. **Auto-Sync:** Saves automatically back up to the `save` subfolder when returning to the main menu, and restore when the game starts.
2. **Manual:** Copy old character files into `save` to restore them. Use **SAVE** → **Import Saves** (to load immediately) or **Back Up Now** (to force a backup).

## Android build

> Run it from the Actions tab with **Android** → **Run workflow**

## Licensing

The engine and port code use GPL-3.0-only; see [LICENSE](LICENSE). Game content
and bundled third-party components may have separate terms. In particular,
media under `/data/gfx` is restricted to use with Tales of Maj'Eyal; see
[COPYING-MEDIA](COPYING-MEDIA) and retain the notices in the source tree.

This is an unofficial community port and is not affiliated with the game
developers.
