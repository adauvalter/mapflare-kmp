// Maps need WebGL, which headless Chrome has only when it may draw without a graphics card.
config.set({
    browsers: ["ChromeWithWebGl"],
    customLaunchers: {
        ChromeWithWebGl: {
            base: "ChromeHeadless",
            flags: ["--no-sandbox", "--use-angle=swiftshader", "--enable-unsafe-swiftshader"],
        },
    },
    client: { mocha: { timeout: 60000 } },
});
