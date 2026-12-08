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
