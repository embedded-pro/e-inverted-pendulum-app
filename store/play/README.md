# Google Play listing

Everything the Play Console asks for at roadmap step 6.3, ready to paste or upload. The release
workflow uploads the app bundle only; the listing is entered once in the Console.

| Console page                     | Source in this folder                                                      |
|----------------------------------|----------------------------------------------------------------------------|
| Store listing: app name          | [listing/en-US/title.txt](listing/en-US/title.txt)                         |
| Store listing: short text        | [listing/en-US/short_description.txt](listing/en-US/short_description.txt) |
| Store listing: full text         | [listing/en-US/full_description.txt](listing/en-US/full_description.txt)   |
| Store listing: app icon          | [graphics/icon-512.png](graphics/icon-512.png), 512 × 512                  |
| Store listing: feature graphic   | [graphics/feature-graphic.png](graphics/feature-graphic.png), 1024 × 500   |
| Store listing: phone screenshots | Not here: capture them on a phone, see below                               |
| App content: privacy policy      | [privacy-policy.md](privacy-policy.md), by its public link on `main`       |
| App content: data safety         | [data-safety.md](data-safety.md)                                           |
| App content: everything else     | [app-content.md](app-content.md)                                           |

## Graphics

`graphics/render.py` draws both images from the launcher artwork. Run it after a change to the
launcher icon: `python3 store/play/graphics/render.py`. It needs Pillow and a bold TrueType font;
pass another font path as the first argument when DejaVu Sans is not installed.

## Screenshots

Play needs at least two phone screenshots. Take them from a release build on a phone, with the demo
robot, so that no real robot is needed:

1. Install the release build. Link to *Pendulum demo* on the *Connect* screen.
2. Arm the demo and drive a little, so that the gauge and the bars move.
3. Take one screenshot of each screen: `adb exec-out screencap -p > drive.png`.

Use *Connect* with the link details, *Drive*, *Tuning* and *Calibration*.

## What only the account owner can do

- Create the app in the Console with the application ID `io.github.embeddedpro.pendulum`.
- Give a developer contact email; it shows on the listing.
- Upload the first bundle by hand and run the closed test (roadmap step 6.4).
