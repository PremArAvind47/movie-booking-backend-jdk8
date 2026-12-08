import { initialStream, streamReducer } from "./hooks";

describe("streamReducer", () => {
  it("start clears the old text", () => {
    const old = { status: "done" as const, text: "old", error: null };
    expect(streamReducer(old, { type: "start" })).toEqual({ status: "streaming", text: "", error: null });
  });

  it("piece adds text", () => {
    let s = streamReducer(initialStream, { type: "start" });
    s = streamReducer(s, { type: "piece", piece: "Hel" });
    s = streamReducer(s, { type: "piece", piece: "lo" });
    expect(s.text).toBe("Hello");
  });

  it("fail keeps the text that already arrived", () => {
    const s = streamReducer({ status: "streaming", text: "Hi", error: null }, { type: "fail", message: "broken" });
    expect(s).toEqual({ status: "error", text: "Hi", error: "broken" });
  });
});
