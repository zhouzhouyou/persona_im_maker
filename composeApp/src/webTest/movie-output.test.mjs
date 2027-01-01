// Run with node --test composeApp/src/webTest/movie-output.test.mjs
import assert from "node:assert/strict";
import {readFile} from "node:fs/promises";
import {test} from "node:test";

const index = new URL("../webMain/resources/index.html", import.meta.url);
const page = await readFile(index, "utf8");
test("the page imports the writer at startup and only opens files on request", async () => {
    assert.match(page, /import \{ pickPersonaMovie \} from "\.\/movie-output\.js"/);
    assert.doesNotMatch(page, /loadPersonaMovie|ffmpeg/i);
    const browser = await import("../webMain/resources/movie-output.js");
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
