// Standalone bundle for Supabase Dashboard Editor: delete-document

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
}

interface AuthContext {
  userId: string;
  email: string;
  isAdmin: boolean;
  adminClient: ReturnType<typeof createClient>;
}

async function verifyAuth(req: Request): Promise<AuthContext> {
  const authHeader = req.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    throw new HttpError(401, "Missing Bearer authorization token.");
  }
  const jwt = authHeader.slice(7).trim();
  const supabaseUrl = Deno.env.get("SUPABASE_URL") || "";
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";
  if (!supabaseUrl || !serviceRoleKey) {
    throw new HttpError(500, "Supabase server environment is not configured.");
  }

  const adminClient = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false },
  });

  const { data, error } = await adminClient.auth.getUser(jwt);
  if (error || !data?.user) {
    throw new HttpError(401, "Invalid or expired user session.");
  }

  const { data: profile } = await adminClient
    .from("profiles")
    .select("role")
    .eq("id", data.user.id)
    .maybeSingle();

  return {
    userId: data.user.id,
    email: data.user.email || "",
    isAdmin: profile?.role === "admin",
    adminClient,
  };
}

class HttpError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

function sanitizeFilename(raw: string): string {
  const base = (raw || "document.pdf").split(/[/\\]/).pop() || "document.pdf";
  const cleaned = base.toLowerCase().replace(/[^a-z0-9._-]/g, "_").replace(/^\.+/, "");
  const limited = cleaned.slice(-64) || "document.pdf";
  return limited.endsWith(".pdf") ? limited : `${limited}.pdf`;
}

function buildFileKey(userId: string, visibility: "private" | "shared", fileName: string): string {
  const safe = sanitizeFilename(fileName);
  const rand = crypto.randomUUID().slice(0, 8);
  return `${visibility}/${userId}/${Date.now()}_${rand}_${safe}`;
}

function isValidFileKeyForUser(fileKey: string, userId: string, isAdmin: boolean): boolean {
  if (!fileKey || fileKey.includes("..") || fileKey.startsWith("/") || fileKey.includes("\\")) {
    return false;
  }
  if (isAdmin) return fileKey.startsWith(`private/${userId}/`) || fileKey.startsWith(`shared/${userId}/`);
  return fileKey.startsWith(`private/${userId}/`);
}

// ---------------------------------------------------------------------------
// Tigris S3-Compatible AWS Signature V4 (Pure Deno WebCrypto)
// ---------------------------------------------------------------------------

interface TigrisConfig {
  accessKeyId: string;
  secretAccessKey: string;
  endpoint: string;
  bucket: string;
  region: string;
}

function getTigrisConfig(): TigrisConfig {
  const accessKeyId = Deno.env.get("TIGRIS_ACCESS_KEY_ID") || "";
  const secretAccessKey = Deno.env.get("TIGRIS_SECRET_ACCESS_KEY") || "";
  const endpoint = (Deno.env.get("TIGRIS_ENDPOINT") || "https://t3.storage.dev").replace(/\/+$/, "");
  const bucket = Deno.env.get("TIGRIS_BUCKET") || "student-materials";
  const region = Deno.env.get("TIGRIS_REGION") || "auto";
  if (!accessKeyId || !secretAccessKey) {
    throw new HttpError(503, "Tigris storage secrets are not configured in Supabase Edge Functions.");
  }
  return { accessKeyId, secretAccessKey, endpoint, bucket, region };
}

function toHex(buf: ArrayBuffer): string {
  return Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

async function sha256Hex(data: string | Uint8Array): Promise<string> {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : data;
  return toHex(await crypto.subtle.digest("SHA-256", bytes));
}

async function hmacSha256(key: ArrayBuffer | Uint8Array, msg: string): Promise<ArrayBuffer> {
  const rawKey = key instanceof Uint8Array ? key : new Uint8Array(key);
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    rawKey,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  return crypto.subtle.sign("HMAC", cryptoKey, new TextEncoder().encode(msg));
}

async function getSigningKey(secret: string, dateStamp: string, region: string): Promise<ArrayBuffer> {
  const kDate = await hmacSha256(new TextEncoder().encode("AWS4" + secret), dateStamp);
  const kRegion = await hmacSha256(kDate, region);
  const kService = await hmacSha256(kRegion, "s3");
  return hmacSha256(kService, "aws4_request");
}

function amzTimestamps(now = new Date()): { amzDate: string; dateStamp: string } {
  const iso = now.toISOString().replace(/[:-]|\.\d{3}/g, "");
  return { amzDate: iso, dateStamp: iso.slice(0, 8) };
}

function encodeS3Path(key: string): string {
  return key.split("/").map((seg) => encodeURIComponent(seg)).join("/");
}

async function createPresignedUrl(
  method: "GET" | "PUT",
  fileKey: string,
  expiresSeconds: number,
): Promise<string> {
  const cfg = getTigrisConfig();
  const endpointUrl = new URL(cfg.endpoint);
  const host = endpointUrl.host;
  const canonicalUri = `/${cfg.bucket}/${encodeS3Path(fileKey)}`;
  const { amzDate, dateStamp } = amzTimestamps();
  const scope = `${dateStamp}/${cfg.region}/s3/aws4_request`;

  const params: [string, string][] = [
    ["X-Amz-Algorithm", "AWS4-HMAC-SHA256"],
    ["X-Amz-Credential", `${cfg.accessKeyId}/${scope}`],
    ["X-Amz-Date", amzDate],
    ["X-Amz-Expires", String(expiresSeconds)],
    ["X-Amz-SignedHeaders", "host"],
  ];
  params.sort((a, b) => a[0].localeCompare(b[0]));
  const canonicalQuery = params
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`)
    .join("&");

  const canonicalRequest = [
    method,
    canonicalUri,
    canonicalQuery,
    `host:${host}\n`,
    "host",
    "UNSIGNED-PAYLOAD",
  ].join("\n");

  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    scope,
    await sha256Hex(canonicalRequest),
  ].join("\n");

  const signingKey = await getSigningKey(cfg.secretAccessKey, dateStamp, cfg.region);
  const signature = toHex(await hmacSha256(signingKey, stringToSign));
  return `${cfg.endpoint}${canonicalUri}?${canonicalQuery}&X-Amz-Signature=${signature}`;
}

async function signedTigrisFetch(
  method: "HEAD" | "GET" | "DELETE",
  fileKey: string,
  extraHeaders: Record<string, string> = {},
): Promise<Response> {
  const cfg = getTigrisConfig();
  const endpointUrl = new URL(cfg.endpoint);
  const host = endpointUrl.host;
  const canonicalUri = `/${cfg.bucket}/${encodeS3Path(fileKey)}`;
  const { amzDate, dateStamp } = amzTimestamps();
  const scope = `${dateStamp}/${cfg.region}/s3/aws4_request`;
  const payloadHash = await sha256Hex("");

  const hdrs: Record<string, string> = {
    host,
    "x-amz-content-sha256": payloadHash,
    "x-amz-date": amzDate,
  };
  for (const [k, v] of Object.entries(extraHeaders)) {
    hdrs[k.toLowerCase()] = v;
  }

  const sortedKeys = Object.keys(hdrs).sort();
  const canonicalHeaders = sortedKeys.map((k) => `${k}:${hdrs[k]}\n`).join("");
  const signedHeaders = sortedKeys.join(";");

  const canonicalRequest = [
    method,
    canonicalUri,
    "",
    canonicalHeaders,
    signedHeaders,
    payloadHash,
  ].join("\n");

  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    scope,
    await sha256Hex(canonicalRequest),
  ].join("\n");

  const signingKey = await getSigningKey(cfg.secretAccessKey, dateStamp, cfg.region);
  const signature = toHex(await hmacSha256(signingKey, stringToSign));
  const authorization =
    `AWS4-HMAC-SHA256 Credential=${cfg.accessKeyId}/${scope}, SignedHeaders=${signedHeaders}, Signature=${signature}`;

  const fetchHeaders: Record<string, string> = {
    ...extraHeaders,
    "x-amz-content-sha256": payloadHash,
    "x-amz-date": amzDate,
    Authorization: authorization,
  };

  return fetch(`${cfg.endpoint}${canonicalUri}`, { method, headers: fetchHeaders });
}


// --- Handler: delete-document ---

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

