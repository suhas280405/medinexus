import React, { createContext, useState, useEffect } from 'react';
import api, { resetCsrf } from '../api/api';

const AuthContext = createContext(null);
export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    localStorage.removeItem('mediway_user'); localStorage.removeItem('mediway_token');
    let active = true;
    api.get('/auth/me').then(response => { if (active) setUser(response.data); })
      .catch(() => { if (active) setUser(null); }).finally(() => { if (active) setLoading(false); });
    const expired = () => { setUser(null); resetCsrf(); };
    window.addEventListener('session-expired', expired);
    return () => { active = false; window.removeEventListener('session-expired', expired); };
  }, []);
  const login = userData => { resetCsrf(); setUser(userData); };
  const logout = async () => { await api.post('/auth/logout'); resetCsrf(); setUser(null); };
  const updateUser = updated => setUser(previous => ({ ...previous, ...updated }));
  const value = { user, login, logout, updateUser, isAuthenticated: !!user, loading,
    isAdmin: () => user?.role === 'ADMIN', isDoctor: () => user?.role === 'DOCTOR', isPatient: () => user?.role === 'PATIENT' };
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};
export default AuthContext;
