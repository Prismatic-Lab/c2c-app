# HTML exam format (Cover to Cover player)

An exam is a small offline web page that the app runs inside a sandboxed WebView.
Import it from the **آزمون‌ها** (Exams) tab with **وارد کردن آزمون**.

## Files
- **Single file:** one `.html` file with its CSS and JS inline. Images can be `data:` URLs.
- **Zip:** a `.zip` with `index.html` at the root (or inside one top folder) plus any assets
  (`.js .css .png .jpg .webp .svg .mp3 .ogg .wav .m4a .mp4 .woff2 .ttf .json`), referenced with **relative** paths
  (`img/q1.png`, `app.js`).
- The `<title>` becomes the exam's name in the list.

## Sandbox rules
- The page is served from a private origin, `https://<exam-id>.exam.c2c/`, only from the exam's own folder.
- **No network:** every request to another host, `file://` or `content://` URL is refused, and the page gets a
  Content-Security-Policy (`connect-src 'self'`). Don't load CDNs (fonts, jQuery, MathJax…); bundle what you need.
- Links to other sites do nothing. `window.open` and pop-ups are disabled.
- JavaScript and `localStorage` work. `localStorage` is per exam, but prefer `C2C.saveState` (below).

## JavaScript bridge: `window.C2C`
| call | what it does |
|---|---|
| `C2C.submit(json)` | Records one attempt. `json` is a **string**: `JSON.stringify({score, max, answers})`. `score` and `max` are numbers; `answers` is anything (object/array) you want to keep. The app shows the score and adds it to the exam's results list. Call it once per finished attempt. |
| `C2C.saveState(str)` | Saves a string (e.g. `JSON.stringify(currentAnswers)`) so the learner can leave and continue later. Replaces the previous state. |
| `C2C.loadState()` | Returns the saved string, or `null` if none. |
| `C2C.version()` | Returns `"1"`. |
| `C2C.close()` | Closes the exam screen. |

The bridge is synchronous. Check for it so the page also works in a normal browser while you develop it:

```js
var hasBridge = typeof window.C2C !== "undefined";
if (hasBridge) {
  var saved = JSON.parse(C2C.loadState() || "{}");
  // ...restore the inputs from `saved`...
}
document.addEventListener("change", function () {
  if (hasBridge) C2C.saveState(JSON.stringify(collectAnswers()));
});
function finish(score, max, answers) {
  if (hasBridge) C2C.submit(JSON.stringify({ score: score, max: max, answers: answers }));
}
```

## Results
Each `submit` is stored with its time: `{time, score, max, answers}`. The Exams tab shows how many attempts there were,
the last score and the best percentage. **نتیجه‌ها** lists every attempt.

## Tips
- Use `<meta name="viewport" content="width=device-width, initial-scale=1">`, and test it on a phone-width screen.
- Use `color-scheme: light dark` (or your own dark styles): the app follows the system's dark mode.
- Use `dir="rtl"` on Persian instructions; keep the English questions `dir="ltr"`.

## Sample
`docs/sample-exam.html` (also built into the app: **آزمون نمونه**) is a 3-question quiz (multiple choice, true/false,
fill-in). It saves progress with `saveState`/`loadState` and submits `{score, max, answers}`.
