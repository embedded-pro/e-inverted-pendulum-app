# Google Play listing

Everything the Play Console asks for at roadmap step 6.3, ready to paste or upload. The release
workflow uploads the app bundle only; the listing is entered once in the Console.

| Console page                     | Source in this folder                                                      |
|----------------------------------|----------------------------------------------------------------------------|
| Store listing: app name          | [listing/en-us/title.txt](listing/en-us/title.txt)                         |
| Store listing: short text        | [listing/en-us/short_description.txt](listing/en-us/short_description.txt) |
| Store listing: full text         | [listing/en-us/full_description.txt](listing/en-us/full_description.txt)   |
| Store listing: app icon          | [graphics/icon-512.png](graphics/icon-512.png), 512 × 512                  |
| Store listing: feature graphic   | [graphics/feature-graphic.png](graphics/feature-graphic.png), 1024 × 500   |
| Store listing: phone screenshots | [screenshots/](screenshots), 1080 × 1920, with captions                    |
| App content: privacy policy      | [privacy-policy.md](privacy-policy.md), by its public link on `main`       |
| App content: data safety         | [data-safety.md](data-safety.md)                                           |
| App content: everything else     | [app-content.md](app-content.md)                                           |

## Graphics

`graphics/mark.svg` is the brand mark: a self-balancing robot that leans inside its balance arc.
`graphics/icon.html` and `graphics/feature-graphic.html` place it on the store images.
`graphics/render.mjs` renders both PNG files with Playwright and Chromium:

```bash
NODE_PATH=$(npm root -g) node store/play/graphics/render.mjs
```

It needs the Inter and Inter Display fonts. Run it after a change to the mark, a template or a raw screenshot.

| Token      | Value                       | Use                           |
|------------|-----------------------------|-------------------------------|
| Background | `#14233D` to `#070A11`      | Diagonal gradient             |
| Primary    | `#7CC0FF` to `#2D6BFF`      | Robot body, highlights        |
| Signal     | `#6FF2D2`                   | Sensor light, status dots     |
| Text       | `#EEF3FA`; muted `#A7B4C8`  | Name; tagline                 |
| Type       | Inter Display Bold; Inter   | Name; body text               |

## Screenshots

`screenshots/` holds the five store screenshots, in upload order. `graphics/render.mjs` frames
each file in `screenshots/raw/` with its caption, using `graphics/screenshot.html`.

The raw files are 1080 × 2160 captures of the debug build with the demo robot, so no robot is
needed. To take new ones on a phone:

1. Install the build. Link to *Pendulum demo* on the *Connect* screen.
2. Arm the demo and hold the stick, so that the gauge and the bars move.
3. Take one screenshot of each screen: `adb exec-out screencap -p > 1-drive.png`.
4. Replace the files in `screenshots/raw/` and run `render.mjs`.

## What only the account owner can do

- Create the app in the Console with the application ID `io.github.embeddedpro.pendulum`.
- Give a developer contact email; it shows on the listing.
- Upload the first bundle by hand and run the closed test (roadmap step 6.4).
