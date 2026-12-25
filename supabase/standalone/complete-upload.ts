// Standalone bundle for Supabase Dashboard Editor: complete-upload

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


// --- Handler: complete-upload ---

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

