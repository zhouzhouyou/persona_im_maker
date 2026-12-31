// Each write resolves only after the browser has accepted the chunk. Never build a movie-sized Blob in JS.
export async function pickPersonaMovie(filename) {
    let handle;
    if (window.isSecureContext && typeof window.showSaveFilePicker === "function") {
        try {
            handle = await window.showSaveFilePicker({
                suggestedName: filename,
                types: [{description: "QuickTime", accept: {"video/quicktime": [".mov"]}}]
            });
        } catch (error) {
            if (error.name === "AbortError") return null;
            throw error;
        }
    } else if (!navigator.storage?.getDirectory) {
        throw new Error("This browser lacks streaming file storage. Use a secure context with file system access.");
    }

    let stream, directory, tempName, worker;
    const removeTemp = async () => {
        if (directory && tempName) await directory.removeEntry(tempName).catch(() => {});
    };
    // Safari versions without createWritable expose OPFS synchronous handles in dedicated workers.
    const send = (data) => new Promise((resolve, reject) => {
        worker.onmessage = ({data}) => data.error ? reject(new Error(data.error)) : resolve();
        worker.onerror = e => reject(new Error(e.message));
        worker.postMessage(data);
    });

    return {
        async open() {
            if (!handle) {
                directory = await navigator.storage.getDirectory();
                tempName = "persona-" + crypto.randomUUID() + ".mov";
                handle = await directory.getFileHandle(tempName, {create: true});
            }
            if (handle.createWritable) {
                stream = await handle.createWritable();
            } else {
                worker = new Worker(new URL("movie-writer.js", import.meta.url));
                await send({handle});
            }
        },
        async write(chunk) {
            if (stream) await stream.write(chunk);
            else await send({chunk});
        },
        async commit() {
            if (stream) await stream.close();
            else {
                await send({close: true});
                worker.terminate();
            }
            if (!directory) return;
            // getFile returns a disk-backed snapshot. Keep the source alive while download starts.
            const url = URL.createObjectURL(await handle.getFile());
            const link = document.createElement("a");
            link.href = url;
            link.download = filename;
            document.body.appendChild(link);
            try { link.click(); }
            finally {
                link.remove();
                setTimeout(() => { URL.revokeObjectURL(url); removeTemp(); }, 60000);
            }
        },
        async abort() {
            if (stream) await stream.abort().catch(() => {});
            if (worker) worker.terminate();
            await removeTemp();
        }
    };
}
