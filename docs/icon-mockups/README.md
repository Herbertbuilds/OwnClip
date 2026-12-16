# OwnClip icon directions

Chosen direction: **4 · Down play**. It ships as a **blue mark on a white
tile**, with the mark scaled to 80% for more breathing room. The launcher
foreground lives in
`app/src/main/res/drawable/ic_launcher_foreground.xml`; the 512 px preview is
`chosen-white-blue.png`.

Five launcher-icon mockups on the same blue (`#2447D8`) and off-white
(`#FBFAF5`) palette. `contact-sheet.png` shows all of them at 280 px; each
concept also has a 512 px PNG and the source SVG.

| File | Direction | Idea |
| --- | --- | --- |
| `01-save-frame` | Save frame | A clip outline with a play mark that points down, like a save. |
| `02-o-play` | O play | A monogram O holding a play triangle. Quiet, brand-like. |
| `03-stacked-frames` | Stacked frames | Two frames; the solid front one says "saved copy". |
| `04-down-play` | Down play | One bold play triangle that becomes a download mark. |
| `05-film-cell` | Film cell | A film frame with sprocket holes and a play mark. |

Notes from the screenshot review:

- 1 and 3 read best at small sizes; both keep a clear silhouette.
- 2 is the most distinctive as a brand mark, but the play triangle is small.
- 4 is the simplest; it is intentionally sparse.
- 5 is the most "video", but the sprocket holes are the first detail to blur.

The adaptive icon safe zone is the centre 66% of the canvas; every mark stays
inside it. To ship one, convert its foreground shapes to a VectorDrawable and
keep the blue as `ic_launcher_background`.
