// Maps need WebGL, which headless browsers have only when they may draw without a graphics card.
// MAPFLARE_BROWSER chooses the browser: chrome (the default), firefox or webkit.
const browser = process.env.MAPFLARE_BROWSER || "chrome";
const launchers = { chrome: "ChromeWithWebGl", firefox: "FirefoxWithWebGl", webkit: "WebkitHeadless" };
if (!(browser in launchers)) throw new Error(`No launcher for the browser ${browser}`);
config.set({
    browsers: [launchers[browser]],
    customLaunchers: {
        ChromeWithWebGl: {
            base: "ChromeHeadless",
            flags: ["--no-sandbox", "--use-angle=swiftshader", "--enable-unsafe-swiftshader"],
        },
        FirefoxWithWebGl: {
            base: "FirefoxHeadless",
            prefs: { "webgl.force-enabled": true },
        },
    },
    client: { mocha: { timeout: 60000 } },
});
if (browser === "firefox") config.plugins.push(require("karma-firefox-launcher"));
if (browser === "webkit") config.plugins.push(require("karma-webkit-launcher"));
