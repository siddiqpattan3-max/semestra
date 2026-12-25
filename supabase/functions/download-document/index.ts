import {
  CORS_HEADERS,
  HttpError,
  createPresignedUrl,
  jsonResponse,
  verifyAuth,
} from "../_shared/tigris.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS_HEADERS });
  if (req.method !== "POST") return jsonResponse({ error: "Method not allowed" }, 405);

  try {
    const auth = await verifyAuth(req);
    const body = await req.json();
    const documentId = String(body?.document_id || "").trim();
    if (!documentId) throw new HttpError(400, "document_id is required.");

    const { data: doc, error } = await auth.adminClient
      .from("documents")
      .select("*")
      .eq("id", documentId)
      .maybeSingle();

    if (error || !doc) throw new HttpError(404, "Document not found.");

    const canAccess =
      doc.owner_id === auth.userId ||
      (doc.visibility === "shared" && doc.status === "published") ||
      auth.isAdmin;

    if (!canAccess) throw new HttpError(403, "You do not have permission to download this document.");

    const expiresIn = 120;
    const downloadUrl = await createPresignedUrl("GET", doc.file_key, expiresIn);

    return jsonResponse({
      download_url: downloadUrl,
      title: doc.title,
      file_size: doc.file_size,
      expires_in: expiresIn,
    });
  } catch (err) {
    if (err instanceof HttpError) return jsonResponse({ error: err.message }, err.status);
    console.error("download-document error");
    return jsonResponse({ error: "Could not generate download link." }, 500);
  }
});
