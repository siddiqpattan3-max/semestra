import {
  CORS_HEADERS,
  HttpError,
  isValidFileKeyForUser,
  jsonResponse,
  signedTigrisFetch,
  verifyAuth,
} from "../_shared/tigris.ts";

const MAX_PDF_BYTES = 10 * 1024 * 1024;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS_HEADERS });
  if (req.method !== "POST") return jsonResponse({ error: "Method not allowed" }, 405);

  try {
    const auth = await verifyAuth(req);
    const body = await req.json();

    const fileKey = String(body?.file_key || "").trim();
    const title = String(body?.title || "").trim().slice(0, 140);
    const description = String(body?.description || "").trim().slice(0, 600);
    const subject = String(body?.subject || "").trim().slice(0, 80);
    const requestedVis = String(body?.visibility || "private").trim().toLowerCase();
    const contribute = Boolean(body?.contribute);

    if (!title) throw new HttpError(400, "Document title is required.");
    if (!isValidFileKeyForUser(fileKey, auth.userId, auth.isAdmin)) {
      throw new HttpError(403, "Invalid or unauthorized file_key.");
    }

    const visibility: "private" | "shared" =
      requestedVis === "shared" && fileKey.startsWith("shared/") ? "shared" : "private";
    if (visibility === "shared" && !auth.isAdmin) {
      throw new HttpError(403, "Only admins can publish shared materials.");
    }
    const status = visibility === "shared" && auth.isAdmin
      ? "published"
      : contribute
      ? "pending_review"
      : "private";

    // Prevent duplicate metadata records
    const { data: dup } = await auth.adminClient
      .from("documents")
      .select("id")
      .eq("file_key", fileKey)
      .maybeSingle();
    if (dup) throw new HttpError(409, "Document already registered.");

    // Verify object actually exists in Tigris and check size
    const headRes = await signedTigrisFetch("HEAD", fileKey);
    if (!headRes.ok) {
      throw new HttpError(404, "Uploaded file not found in Tigris storage.");
    }
    const actualSize = Number(headRes.headers.get("content-length") || "0");
    if (!Number.isFinite(actualSize) || actualSize < 5 || actualSize > MAX_PDF_BYTES) {
      await signedTigrisFetch("DELETE", fileKey).catch(() => {});
      throw new HttpError(400, "Uploaded file size is invalid or exceeds 10 MB.");
    }

    // Verify PDF magic header (%PDF-) instead of trusting file extension
    const rangeRes = await signedTigrisFetch("GET", fileKey, { Range: "bytes=0-4" });
    if (!rangeRes.ok) {
      throw new HttpError(400, "Could not inspect uploaded file header.");
    }
    const headerBytes = new Uint8Array(await rangeRes.arrayBuffer());
    const headerStr = new TextDecoder().decode(headerBytes);
    if (!headerStr.startsWith("%PDF-")) {
      await signedTigrisFetch("DELETE", fileKey).catch(() => {});
      throw new HttpError(400, "Invalid PDF content (missing %PDF- signature).");
    }

    const { data: inserted, error: insertErr } = await auth.adminClient
      .from("documents")
      .insert({
        title,
        description,
        file_key: fileKey,
        owner_id: auth.userId,
        subject,
        file_size: actualSize,
        visibility,
        status,
      })
      .select("*")
      .single();

    if (insertErr) {
      throw new HttpError(500, "Could not save document metadata.");
    }

    return jsonResponse({ document: inserted }, 201);
  } catch (err) {
    if (err instanceof HttpError) return jsonResponse({ error: err.message }, err.status);
    console.error("complete-upload error");
    return jsonResponse({ error: "Could not finalize upload." }, 500);
  }
});
