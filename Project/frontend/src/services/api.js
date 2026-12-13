const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api/v1';
const ROOT_API_BASE_URL = API_BASE_URL.replace(/\/api\/v1\/?$/, '/api');

async function request(endpoint, options = {}, baseUrl = API_BASE_URL) {
  const token = localStorage.getItem('token');
  const headers = {
    ...(options.isMultipart ? {} : { 'Content-Type': 'application/json' }),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...options.headers,
  };

  const config = {
    ...options,
    headers,
  };

  let response;
  try {
    response = await fetch(`${baseUrl}${endpoint}`, config);
  } catch (networkErr) {
    throw new Error('Unable to reach the server. Please check if backend services are running.');
  }

  if (response.status === 401 && !endpoint.startsWith('/auth/login')) {
    window.dispatchEvent(new Event('auth:unauthorized'));
  }

  // Handle binary/blob response (like CSV exports)
  if (options.isBlob) {
    if (!response.ok) {
      const errorJson = await response.json().catch(() => ({}));
      throw new Error(errorJson.message || `Export failed with status ${response.status}`);
    }
    return response.blob();
  }

  const data = await response.json().catch(() => ({}));

  if (!response.ok) {
    const errorMsg =
      data.message ||
      (data.errors && typeof data.errors === 'object'
        ? Object.values(data.errors).join(', ')
        : null) ||
      `Request failed (${response.status})`;
    const err = new Error(errorMsg);
    err.status = response.status;
    err.data = data;
    throw err;
  }

  return data;
}

const toQueryString = (params = {}) =>
  new URLSearchParams(
    Object.fromEntries(Object.entries(params).filter(([, v]) => v !== '' && v != null))
  ).toString();

export const api = {
  auth: {
    login: (credentials) =>
      request('/auth/login', {
        method: 'POST',
        body: JSON.stringify(credentials),
      }),
    me: () => request('/auth/me'),
    sendPasswordResetOtp: (identifier) =>
      request('/auth/forgot-password/send-otp', {
        method: 'POST',
        body: JSON.stringify({ identifier }),
      }),
    verifyOtp: (email, otp) =>
      request('/auth/forgot-password/verify-otp', {
        method: 'POST',
        body: JSON.stringify({ email, otp }),
      }),
    resetPassword: (email, otp, newPassword) =>
      request('/auth/forgot-password/reset', {
        method: 'POST',
        body: JSON.stringify({ email, otp, newPassword }),
      }),
    changePassword: (currentPassword, newPassword) =>
      request('/auth/change-password', {
        method: 'POST',
        body: JSON.stringify({ currentPassword, newPassword }),
      }),
    changeUsername: (newUsername) =>
      request('/auth/change-username', {
        method: 'POST',
        body: JSON.stringify({ newUsername }),
      }),
    forgotPasswordMobile: (mobileNumber) =>
      request('/auth/forgot-password', {
        method: 'POST',
        body: JSON.stringify({ mobileNumber }),
      }, ROOT_API_BASE_URL),
    verifyResetOtp: (mobileNumber, otp) =>
      request('/auth/verify-reset-otp', {
        method: 'POST',
        body: JSON.stringify({ mobileNumber, otp }),
      }, ROOT_API_BASE_URL),
    resetPasswordMobile: (mobileNumber, otp, newPassword, confirmPassword) =>
      request('/auth/reset-password', {
        method: 'POST',
        body: JSON.stringify({ mobileNumber, otp, newPassword, confirmPassword }),
      }, ROOT_API_BASE_URL),
    firstLoginSendOtp: () =>
      request('/auth/first-login/send-otp', { method: 'POST' }, ROOT_API_BASE_URL),
    firstLoginVerifyOtp: (otp) =>
      request('/auth/first-login/verify-otp', {
        method: 'POST',
        body: JSON.stringify({ otp }),
      }, ROOT_API_BASE_URL),
    firstLoginChangePassword: (newPassword, confirmPassword) =>
      request('/auth/first-login/change-password', {
        method: 'POST',
        body: JSON.stringify({ newPassword, confirmPassword }),
      }, ROOT_API_BASE_URL),
  },

  staff: {
    getAll: (params = {}) => {
      const query = toQueryString(params);
      return request(`/staff${query ? `?${query}` : ''}`);
    },
    getById: (id) => request(`/staff/${id}`),
    getNextCode: () => request('/staff/next-code'),
    create: (data) =>
      request('/staff', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    update: (id, data) =>
      request(`/staff/${id}`, {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
    updateStatus: (id, active) =>
      request(`/staff/${id}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ active }),
      }),
    updateBiometric: (id, data) =>
      request(`/staff/${id}/biometric-enrollment`, {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    enrollBiometric: (id, data) =>
      request(`/staff/${id}/enroll-biometric`, {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    deleteBiometric: (id) =>
      request(`/staff/${id}/biometric`, {
        method: 'DELETE',
      }),
    getBiometricStatus: (id) => request(`/staff/${id}/biometric-status`),
    getMyBiometricStatus: () => request('/staff/me/biometric-status'),
    enrollMyBiometric: (data) =>
      request('/staff/me/enroll-biometric', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
  },

  sessions: {
    getActive: () => request('/attendance-sessions/active'),
    getDepartments: () => request('/attendance-sessions/departments'),
    getAll: (params = {}) => {
      const query = toQueryString(params);
      return request(`/attendance-sessions${query ? `?${query}` : ''}`);
    },
    getById: (id) => request(`/attendance-sessions/${id}`),
    create: (data) =>
      request('/attendance-sessions', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    close: (id) =>
      request(`/attendance-sessions/${id}/close`, {
        method: 'PATCH',
      }),
  },

  attendance: {
    mark: (data) =>
      request('/attendance/mark', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    getAll: (params = {}) => {
      const query = toQueryString(params);
      return request(`/attendance${query ? `?${query}` : ''}`);
    },
    getById: (id) => request(`/attendance/${id}`),
    correct: (id, data) =>
      request(`/attendance/${id}/correct`, {
        method: 'PATCH',
        body: JSON.stringify(data),
      }),
  },

  dashboard: {
    getSummary: () => request('/dashboard/summary'),
    getStaffSummary: () => request('/dashboard/staff-summary'),
  },

  reports: {
    getAttendance: (params = {}) => {
      const query = toQueryString(params);
      return request(`/reports/attendance${query ? `?${query}` : ''}`);
    },
    getVerificationLogs: (params = {}) => {
      const query = toQueryString(params);
      return request(`/reports/verification-logs${query ? `?${query}` : ''}`);
    },
    exportCsv: async (params = {}) => {
      const query = toQueryString(params);
      return request(`/reports/attendance/export${query ? `?${query}` : ''}`, {
        isBlob: true,
      });
    },
  },

  departments: {
    getAll: (activeOnly = false) => request(`/departments?activeOnly=${activeOnly}`),
    create: (data) =>
      request('/departments', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    update: (id, data) =>
      request(`/departments/${id}`, {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
  },

  designations: {
    getAll: (activeOnly = false) => request(`/designations?activeOnly=${activeOnly}`),
    create: (data) =>
      request('/designations', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    update: (id, data) =>
      request(`/designations/${id}`, {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
  },

  policies: {
    getActive: () => request('/policies'),
    update: (data) =>
      request('/policies', {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
  },

  leaves: {
    getTypes: () => request('/leaves/types'),
    getMyBalances: (year) => request(`/leaves/balances/me${year ? `?year=${year}` : ''}`),
    getStaffBalances: (staffId, year) =>
      request(`/leaves/balances/${staffId}${year ? `?year=${year}` : ''}`),
    apply: (data) =>
      request('/leaves', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    getMine: () => request('/leaves/me'),
    getAll: (status) => request(`/leaves${status ? `?status=${encodeURIComponent(status)}` : ''}`),
    decide: (id, approve, remarks = '') =>
      request(`/leaves/${id}/decision`, {
        method: 'PATCH',
        body: JSON.stringify({ approve, remarks }),
      }),
  },

  onDuty: {
    apply: (data) =>
      request('/on-duty', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    getMine: () => request('/on-duty/me'),
    getAll: (status) =>
      request(`/on-duty${status ? `?status=${encodeURIComponent(status)}` : ''}`),
    decide: (id, approve, remarks = '') =>
      request(`/on-duty/${id}/decision`, {
        method: 'PATCH',
        body: JSON.stringify({ approve, remarks }),
      }),
  },

  holidays: {
    getAll: () => request('/holidays'),
    create: (data) =>
      request('/holidays', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    remove: (id) =>
      request(`/holidays/${id}`, {
        method: 'DELETE',
      }),
  },

  corrections: {
    submit: (data) =>
      request('/attendance-corrections', {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    getMine: () => request('/attendance-corrections/me'),
    getAll: (status) =>
      request(
        `/attendance-corrections${status ? `?status=${encodeURIComponent(status)}` : ''}`
      ),
    decide: (id, approve, remarks = '') =>
      request(`/attendance-corrections/${id}/decision`, {
        method: 'PATCH',
        body: JSON.stringify({ approve, remarks }),
      }),
  },

  salary: {
    getStructures: () => request('/salary/structures'),
    updateStructure: (staffId, data) =>
      request(`/salary/structures/${staffId}`, {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
    calculate: (year, month, staffId) => {
      const q = toQueryString({ year, month, staffId });
      return request(`/salary/calculate?${q}`, { method: 'POST' });
    },
    getDeductions: (year, month) => {
      const q = toQueryString({ year, month });
      return request(`/salary/deductions${q ? `?${q}` : ''}`);
    },
    getMyDeductions: () => request('/salary/deductions/me'),
  },

  performance: {
    getTimings: () => request('/performance/timings'),
  },
};
