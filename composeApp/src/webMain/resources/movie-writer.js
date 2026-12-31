let output;
self.onmessage = async ({data}) => {
    try {
        if (data.handle) {
            output = await data.handle.createSyncAccessHandle();
        } else if (data.chunk) {
            const bytes = new Uint8Array(await data.chunk.arrayBuffer());
            let offset = 0;
            while (offset < bytes.length) {
                const written = output.write(bytes.subarray(offset));
                if (!written) throw new Error("Unable to write video to browser storage");
                offset += written;
            }
        } else if (data.close) {
            output.flush();
            output.close();
        }
        self.postMessage({});
    } catch (error) {
        if (output) output.close();
        self.postMessage({error: error.message});
    }
};
