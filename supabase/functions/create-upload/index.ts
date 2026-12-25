import {
  CORS_HEADERS,
  HttpError,
  buildFileKey,
  createPresignedUrl,
  jsonResponse,
  verifyAuth,
} from "../_shared/tigris.ts";

const MAX_PDF_BYTES = 10 * 1024 * 1024; // 10 MB initial limit

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS_HEADERS });
  if (req.method !== "POST") return jsonResponse({ error: "Method not allowed" }, 405);

  try {
    const auth = await verifyAuth(req);
    const body = await req.json();

    const fileName = String(body?.file_name || "").trim();
    const contentType = String(body?.content_type || "").trim().toLowerCase();
    const fileSize = Number(body?.file_size || 0);
    const requestedVis = String(body?.visibility || "private").trim().toLowerCase();

    if (!fileName) throw new HttpError(400, "file_name is required.");
    if (contentType !== "application/pdf") {
      throw new HttpError(400, "Only PDF files (application/pdf) are allowed.");
    }
    if (!Number.isFinite(fileSize) || fileSize < 1 || fileSize > MAX_PDF_BYTES) {
      throw new HttpError(400, "PDF size must be between 1 byte and 10 MB.");
    }

    const visibility: "private" | "shared" = requestedVis === "shared" ? "shared" : "private";
    if (visibility === "shared" && !auth.isAdmin) {
      throw new HttpError(403, "Only admins can upload shared study materials.");
    }

    const fileKey = buildFileKey(auth.userId, visibility, fileName);
    const expiresIn = 300;
    const uploadUrl = await createPresignedUrl("PUT", fileKey, expiresIn);

    return jsonResponse({
      upload_url: uploadUrl,
      file_key: fileKey,
      visibility,
      expires_in: expiresIn,
    });
  } catch (err) {
    if (err instanceof HttpError) return jsonResponse({ error: err.message }, err.status);
    console.error("create-upload error");
    return jsonResponse({ error: "Could not create upload URL." }, 500);
  }
});
