// Run with node --test composeApp/src/webTest/movie-output.test.mjs
import assert from "node:assert/strict";
import {readFile} from "node:fs/promises";
import {test} from "node:test";

const index = new URL("../webMain/resources/index.html", import.meta.url);
const page = await readFile(index, "utf8");
const loader = page.match(/<script>([^]*?loadPersonaMovie[^]*?)<\/script>/)[1];

test("writer loads only on confirmation, retries after failure and shares the loaded module", async () => {
    assert.doesNotMatch(page, /(?:src|href)=["'][^"']*(?:movie-output|movie-writer|ffmpeg)/i);
    const browser = {};
    let requests = 0;
    const document = {get baseURI() {
        requests++;
        return requests === 1 ? new URL("offline/", index).href : index.href;
    }};
    new Function("window", "document", loader)(browser, document);
    assert.equal(requests, 0);
    assert.equal(browser.personaMovieReady(), false);
    await assert.rejects(browser.loadPersonaMovie());
    assert.equal(browser.personaMovieReady(), false);
    const retry = browser.loadPersonaMovie();
    assert.equal(retry, browser.loadPersonaMovie());
    await retry;
    assert.equal(browser.personaMovieReady(), true);
    await browser.loadPersonaMovie();
    assert.equal(requests, 2);
    const events = [];
    globalThis.window = {
        isSecureContext: true,
        showSaveFilePicker: async ({suggestedName}) => {
            events.push(suggestedName);
            return {createWritable: async () => ({
                write: async chunk => events.push(chunk.size),
                close: async () => events.push("commit"),
                abort: async () => events.push("abort"),
            })};
        }
    };
    const destination = await browser.pickPersonaMovie("clip.mov");
    await destination.open();
    await destination.write(new Blob(["abc"]));
    await destination.write(new Blob(["de"]));
    await destination.commit();
    assert.deepEqual(events, ["clip.mov", 3, 2, "commit"]);
    const cancelled = await browser.pickPersonaMovie("other.mov");
    await cancelled.open();
    await cancelled.abort();
    assert.equal(events.at(-1), "abort");
    window.showSaveFilePicker = async () => { throw new DOMException("cancelled", "AbortError"); };
    assert.equal(await browser.pickPersonaMovie("cancel.mov"), null);
});

test("fallback streams to private storage and removes its temporary file on abort", async t => {
    const {pickPersonaMovie} = await import("../webMain/resources/movie-output.js");
    const events = [];
    const dir = {
        async getFileHandle(name) {
            events.push(["open", name]);
            return {
                createWritable: async () => ({
                    async write(bytes) { events.push(["write", bytes.size]); },
                    async abort() { events.push(["abort"]); }
                })
            };
        },
        async removeEntry(name) { events.push(["delete", name]); }
    };
    globalThis.window = {isSecureContext: true};
    const original = Object.getOwnPropertyDescriptor(globalThis, "navigator");
    Object.defineProperty(globalThis, "navigator", {
        configurable: true, value: {storage: {getDirectory: async () => dir}}
    });
    t.after(() => Object.defineProperty(globalThis, "navigator", original));
    const destination = await pickPersonaMovie("test.mov");
    assert.equal(events.length, 0);
    await destination.open();
    await destination.write(new Blob(["frame"]));
    await destination.abort();
    assert.deepEqual(events.map(([action]) => action), ["open", "write", "abort", "delete"]);
    assert.equal(events[0][1], events[3][1]);
});
