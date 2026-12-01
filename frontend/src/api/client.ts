import { ApiError } from './ApiError';
import type { ApiMethod, ApiRequest, ApiTransportResponse, RanikBridge } from './contracts';

function parseJson<T>(body: string): T {
  try {
    return JSON.parse(body) as T;
  } catch {
    throw new ApiError(502, 'INVALID_RESPONSE', 'El servicio local devolvió una respuesta no válida.');
  }
}

function errorFromResponse(response: ApiTransportResponse): ApiError {
  if (response.status === 401) {
    return new ApiError(401, 'UNAUTHORIZED', 'La sesión local no es válida. Reinicia la aplicación.');
  }

  let payload: { code?: string; message?: string; details?: Record<string, string> } = {};
  try {
    payload = JSON.parse(response.body) as typeof payload;
  } catch {
    // No se propagan cuerpos no estructurados ni detalles técnicos al usuario.
  }

  if (response.status >= 500) {
    return new ApiError(response.status, payload.code ?? 'SERVER_ERROR', 'Ocurrió un error en el servicio local.');
  }

  return new ApiError(
    response.status,
    payload.code ?? 'REQUEST_FAILED',
    payload.message ?? 'No fue posible completar la solicitud.',
    payload.details ?? {},
  );
}

export async function apiRequest<TResponse>(
  path: string,
  method: ApiMethod = 'GET',
  body?: unknown,
): Promise<TResponse> {
  const bridge = window.ranik as RanikBridge | undefined;
  if (!bridge?.api?.request) {
    throw new ApiError(0, 'DESKTOP_BRIDGE_UNAVAILABLE', 'La comunicación local no está disponible.');
  }

  const request: ApiRequest = { path, method, ...(body === undefined ? {} : { body }) };
  let response: ApiTransportResponse;
  try {
    response = await bridge.api.request(request);
  } catch {
    throw new ApiError(0, 'LOCAL_SERVICE_UNAVAILABLE', 'No se pudo contactar el servicio local.');
  }

  if (response.status < 200 || response.status >= 300) throw errorFromResponse(response);
  if (!response.body) return undefined as TResponse;
  return parseJson<TResponse>(response.body);
}
