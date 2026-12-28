export interface Violation {
  path: string;
  message: string;
}

/** Error reported by the backend as `application/problem+json`, or a connection failure. */
export class ApiError extends Error {
  readonly status: number;
  readonly violations: Violation[];

  constructor(status: number, message: string, violations: Violation[] = []) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.violations = violations;
  }
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE';
  /** Sent as JSON, except for a form with a file. */
  body?: unknown;
  signal?: AbortSignal;
}

async function toError(response: Response): Promise<ApiError> {
  const isJson = response.headers.get('content-type')?.includes('json') ?? false;
  const problem = isJson ? ((await response.json()) as { detail?: string; violations?: Violation[] }) : {};
  const fallback =
    response.status >= 500 ? 'Serwer obliczeń nie odpowiada poprawnie.' : `Żądanie odrzucone (kod ${response.status}).`;
  return new ApiError(response.status, problem.detail ?? fallback, problem.violations);
}

export async function send(path: string, { method = 'GET', body, signal }: RequestOptions = {}): Promise<Response> {
  const isForm = body instanceof FormData;
  let response: Response;
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      signal,
      headers: body === undefined || isForm ? undefined : { 'Content-Type': 'application/json' },
      body: body === undefined || isForm ? body : JSON.stringify(body),
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error;
    }
    throw new ApiError(0, 'Brak połączenia z serwerem. Sprawdź, czy backend działa.');
  }
  if (!response.ok) {
    throw await toError(response);
  }
  return response;
}

export async function request<T>(path: string, options?: RequestOptions): Promise<T> {
  const response = await send(path, options);
  return (await response.json()) as T;
}
