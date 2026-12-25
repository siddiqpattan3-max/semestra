import {
  CORS_HEADERS,
  HttpError,
  jsonResponse,
  signedTigrisFetch,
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

    const canDelete =
      auth.isAdmin ||
      (doc.owner_id === auth.userId && doc.visibility === "private");

    if (!canDelete) {
      throw new HttpError(403, "Only owners (private) or admins (shared) can delete this document.");
    }

    const delObj = await signedTigrisFetch("DELETE", doc.file_key);
    if (!delObj.ok && delObj.status !== 404) {
      throw new HttpError(502, "Failed to delete file from Tigris storage.");
    }

    const { error: dbErr } = await auth.adminClient
      .from("documents")
      .delete()
      .eq("id", documentId);

    if (dbErr) throw new HttpError(500, "Storage deleted, but database cleanup failed.");

    return jsonResponse({ deleted: true, id: documentId });
  } catch (err) {
    if (err instanceof HttpError) return jsonResponse({ error: err.message }, err.status);
    console.error("delete-document error");
    return jsonResponse({ error: "Could not delete document." }, 500);
  }
});
