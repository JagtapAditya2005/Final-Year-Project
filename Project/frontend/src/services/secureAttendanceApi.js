const RAW_API_BASE = import.meta.env.VITE_API_BASE_URL || '/api/v1';
const SECURE_API_BASE = RAW_API_BASE.replace(/\/api\/v1\/?$/, '/api');

async function secureRequest(path, options = {}) {
  const token = localStorage.getItem('token');
  const headers = {
    ...(options.isMultipart ? {} : { 'Content-Type': 'application/json' }),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...options.headers,
  };

  let response;
  try {
    response = await fetch(`${SECURE_API_BASE}${path}`, {
      ...options,
      headers,
    });
  } catch (err) {
    throw new Error('Unable to reach backend verification service.');
  }

  if (response.status === 401) {
    window.dispatchEvent(new Event('auth:unauthorized'));
  }

  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    const error = new Error(data.message || `Verification request failed (${response.status})`);
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}

export const secureAttendanceApi = {
  verifyLocation: (sessionId, { lat, lng, clientTimestamp, requestType = 'CHECK_IN' }) =>
    secureRequest(`/sessions/${sessionId}/verify-location`, {
      method: 'POST',
      body: JSON.stringify({ lat, lng, clientTimestamp, requestType }),
    }),

  verifyFace: (
    sessionId,
    { locationToken, frames, meta, requestType = 'CHECK_IN', cameraCaptureMs, deviceInfo }
  ) => {
    const formData = new FormData();
    formData.append('locationToken', locationToken);
    if (meta) {
      formData.append('meta', JSON.stringify(meta));
    }
    formData.append('requestType', requestType);
    if (cameraCaptureMs != null) {
      formData.append('cameraCaptureMs', String(Math.round(cameraCaptureMs)));
    }
    if (deviceInfo) {
      formData.append('deviceInfo', deviceInfo);
    }
    frames.forEach((blob, idx) => {
      formData.append('frames', blob, `frame_${idx + 1}.jpg`);
    });

    return secureRequest(`/sessions/${sessionId}/verify-face`, {
      method: 'POST',
      body: formData,
      isMultipart: true,
    });
  },
};
