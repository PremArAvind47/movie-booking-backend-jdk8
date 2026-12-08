import { describe, expect, it } from "vitest";
import { decodeToken } from "./api";

// A real-shaped token: header.payload.signature (the signature is not checked here).
function fakeToken(payload: object) {
  const b64 = (o: object) => Buffer.from(JSON.stringify(o)).toString("base64url");
  return `${b64({ alg: "HS256" })}.${b64(payload)}.sig`;
}

describe("decodeToken", () => {
  it("reads the username and the roles", () => {
    const t = fakeToken({ sub: "admin", roles: ["ROLE_ADMIN"] });
    expect(decodeToken(t)).toEqual({ sub: "admin", roles: ["ROLE_ADMIN"] });
  });

  it("gives an empty list when there are no roles", () => {
    expect(decodeToken(fakeToken({ sub: "x" })).roles).toEqual([]);
  });
});

import { parseSse } from "./api";

describe("parseSse", () => {
  it("reads full messages and keeps pieces that start with a space", () => {
    expect(parseSse("data:Hello\n\ndata: world\n\n")).toEqual({ pieces: ["Hello", " world"], rest: "" });
  });

  it("keeps an unfinished message for the next read", () => {
    expect(parseSse("data:One\n\ndata:Tw")).toEqual({ pieces: ["One"], rest: "data:Tw" });
  });

  it("understands Windows line ends", () => {
    expect(parseSse("data:A\r\n\r\n").pieces).toEqual(["A"]);
  });
});
