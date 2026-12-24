import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { 
  Users, 
  FileText, 
  Calendar, 
  Activity, 
  Plus, 
  Edit, 
  Trash2, 
  Search, 
  Filter, 
  Save, 
  X, 
  TrendingUp, 
  Clock, 
  CheckCircle, 
  AlertCircle, 
  Download, 
  User, 
  Eye, 
  Check, 
  XCircle, 
  Stethoscope, 
  Phone, 
  ShieldAlert, 
  Pill, 
  Heart, 
  Printer, 
  ArrowRight
} from 'lucide-react';
import { Card, CardHeader, CardTitle, CardContent } from '../components/ui/card';
import { Button } from '../components/ui/button';
import { Input } from '../components/ui/input';
import { Select } from '../components/ui/select';
import { Badge } from '../components/ui/badge';
import { useAuth } from '../hooks/useAuth';
import api from '../api/api';
import { endpoints } from '../api/endpoints';

const DoctorDashboard = () => {
  const { user } = useAuth();
  const [medicalRecords, setMedicalRecords] = useState([]);
  const [myPatients, setMyPatients] = useState([]);
  const [appointments, setAppointments] = useState([]);
  const [doctorProfile, setDoctorProfile] = useState(null);
  const [loading, setLoading] = useState(true);

  // Tab & View States
  const [activeTab, setActiveTab] = useState('overview'); // 'overview' | 'appointments' | 'patients' | 'records'
  const [appointmentFilter, setAppointmentFilter] = useState('ALL'); // 'ALL' | 'TODAY' | 'UPCOMING' | 'COMPLETED' | 'CANCELLED'

  // Modals
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [showEditModal, setShowEditModal] = useState(false);
  const [selectedRecordForDetail, setSelectedRecordForDetail] = useState(null);
  const [selectedPatientForDetail, setSelectedPatientForDetail] = useState(null);
  const [selectedRecord, setSelectedRecord] = useState(null);

  // Search & Filters
  const [searchTerm, setSearchTerm] = useState('');
  const [filterPatient, setFilterPatient] = useState('');
  const [patientSearchQuery, setPatientSearchQuery] = useState('');
  const [appointmentSearchQuery, setAppointmentSearchQuery] = useState('');

  // Status updates & Toast feedback
  const [statusUpdatingId, setStatusUpdatingId] = useState(null);
  const [toastMessage, setToastMessage] = useState(null);
  const [showScheduleModal, setShowScheduleModal] = useState(false);
  const [scheduleRules, setScheduleRules] = useState([]);
  const [clinicTimezone, setClinicTimezone] = useState('UTC');
  const [savingSchedule, setSavingSchedule] = useState(false);

  const showToast = (message, type = 'success') => {
    setToastMessage({ message, type });
    setTimeout(() => setToastMessage(null), 3500);
  };

  // Form state for creating/editing medical records
  const [formData, setFormData] = useState({
    patientId: '',
    appointmentId: '',
    diagnosis: '',
    treatment: '',
    prescription: '',
    notes: '',
    correctionReason: ''
  });

  const fetchDashboardData = useCallback(async () => {
    setLoading(true);
    const doctorId = user?.id;
    try {
      // 1. Fetch doctor profile
      try {
        const doctorResponse = await api.get(`/doctors/${doctorId}`);
        setDoctorProfile(doctorResponse.data);
      } catch (err) {
        console.error('Error fetching doctor profile:', err);
      }

      // 2. Fetch appointments for this doctor
      let appointmentsData = [];
      try {
        const appointmentsResponse = await api.get(`/doctors/${doctorId}/appointments`);
        if (Array.isArray(appointmentsResponse.data)) {
          appointmentsData = appointmentsResponse.data;
        }
      } catch (err) {
        console.error('Error fetching appointments:', err);
      }
      setAppointments(appointmentsData);

      // 3. Fetch all patients
      let patientsData = [];
      try {
        const patientsResponse = await api.get('/patients');
        if (Array.isArray(patientsResponse.data)) {
          patientsData = patientsResponse.data;
        }
      } catch (err) {
        console.error('Error fetching patients:', err);
      }
      setMyPatients(patientsData);

      // 4. Fetch medical records for this doctor
      let recordsData = [];
      try {
        const recordsResponse = await api.get(`/medical-records/doctor/${doctorId}`);
        if (Array.isArray(recordsResponse.data)) {
          recordsData = recordsResponse.data;
        }
      } catch (err) {
        console.warn('Fallback to all medical records:', err);
        try {
          const fallbackResp = await api.get('/medical-records');
          if (Array.isArray(fallbackResp.data)) {
            recordsData = fallbackResp.data.filter(r => r.doctorId === doctorId || !r.doctorId);
          }
        } catch (e) {
          console.error('Error fetching medical records:', e);
        }
      }
      setMedicalRecords(recordsData);

    } catch (error) {
      console.error('Error fetching dashboard data:', error);
    } finally {
      setLoading(false);
    }
  }, [user?.id]);

  useEffect(() => {
    fetchDashboardData();
  }, [fetchDashboardData]);

  // Helper getters
  const getPatient = useCallback((patientId) => {
    return myPatients.find(p => p.id === Number(patientId) || p.id === patientId);
  }, [myPatients]);

  const getPatientName = useCallback((patientId) => {
    const patient = getPatient(patientId);
    return patient ? patient.name : `Patient #${patientId}`;
  }, [getPatient]);

  const calculateAge = (dobString) => {
    if (!dobString) return null;
    const birthDate = new Date(dobString);
    const difference = Date.now() - birthDate.getTime();
    const ageDate = new Date(difference);
    return Math.abs(ageDate.getUTCFullYear() - 1970);
  };

  // Appointment Status Updater
  const handleUpdateAppointmentStatus = async (appointmentId, newStatus) => {
    setStatusUpdatingId(appointmentId);
    try {
      await api.put(`/appointments/${appointmentId}/status`, { status: newStatus });
      setAppointments(prev => prev.map(apt => 
        apt.id === appointmentId ? { ...apt, status: newStatus } : apt
      ));
      showToast(`Appointment marked as ${newStatus}!`);
    } catch (error) {
      console.error('Error updating status:', error);
      showToast(error.response?.data?.message || 'Failed to update appointment status.', 'error');
    } finally {
      setStatusUpdatingId(null);
    }
  };

  const openScheduleModal = async () => {
    const doctorId = user?.id;
    if (!doctorId) return;
    try {
      const response = await api.get(endpoints.getDoctorAvailability(doctorId));
      setClinicTimezone(response.data.clinicTimezone || 'UTC');
      setScheduleRules((response.data.rules || []).map(rule => ({
        ...rule,
        startTime: String(rule.startTime || '09:00').slice(0, 5),
        endTime: String(rule.endTime || '17:00').slice(0, 5),
      })));
      setShowScheduleModal(true);
    } catch (err) {
      showToast(err.response?.data?.message || 'Failed to load availability schedule.', 'error');
    }
  };

  const handleSaveSchedule = async (e) => {
    e.preventDefault();
    const doctorId = user?.id;
    if (!doctorId) return;
    setSavingSchedule(true);
    try {
      await api.put(endpoints.updateDoctorAvailability(doctorId), { rules: scheduleRules });
      showToast('Clinic availability schedule updated!');
      setShowScheduleModal(false);
    } catch (err) {
      showToast(err.response?.data?.message || 'Failed to save availability schedule.', 'error');
    } finally {
      setSavingSchedule(false);
    }
  };

  // Create Medical Record
  const handleCreateRecord = async (e) => {
    e.preventDefault();
    if (!formData.patientId) {
      alert('Please select a patient.');
      return;
    }
    try {
      const payload = {
        patientId: Number(formData.patientId),
        doctorId: user?.id,
        appointmentId: formData.appointmentId ? Number(formData.appointmentId) : null,
        diagnosis: formData.diagnosis,
        treatment: formData.treatment,
        prescription: formData.prescription,
        notes: formData.notes,
        recordDate: new Date().toISOString()
      };

      await api.post('/medical-records', payload);
      showToast('Clinical medical record created successfully!');
      setShowCreateModal(false);
      resetForm();
      fetchDashboardData();
    } catch (error) {
      console.error('Error creating medical record:', error);
      showToast('Error creating medical record.', 'error');
    }
  };

  // Edit Medical Record
  const handleEditRecord = async (e) => {
    e.preventDefault();
    try {
      const payload = {
        diagnosis: formData.diagnosis,
        treatment: formData.treatment,
        prescription: formData.prescription,
        notes: formData.notes,
        correctionReason: formData.correctionReason || null
      };
      await api.put(`/medical-records/${selectedRecord.id}`, payload);
      showToast('Medical record updated successfully!');
      setShowEditModal(false);
      resetForm();
      fetchDashboardData();
    } catch (error) {
      console.error('Error updating medical record:', error);
      showToast('Error updating medical record.', 'error');
    }
  };

  // Delete Medical Record
  const handleDeleteRecord = async (recordId) => {
    if (window.confirm('Are you sure you want to delete this clinical record?')) {
      try {
        await api.delete(`/medical-records/${recordId}`);
        showToast('Medical record removed successfully!');
        setMedicalRecords(prev => prev.filter(r => r.id !== recordId));
      } catch (error) {
        console.error('Error deleting medical record:', error);
        showToast('Error deleting record.', 'error');
      }
    }
  };

  const openEditModal = (record) => {
    setSelectedRecord(record);
    setFormData({
      patientId: record.patientId,
      appointmentId: record.appointmentId || '',
      diagnosis: record.diagnosis || '',
      treatment: record.treatment || '',
      prescription: record.prescription || '',
      notes: record.notes || ''
    });
    setShowEditModal(true);
  };

  const resetForm = () => {
    setFormData({
      patientId: '',
      appointmentId: '',
      diagnosis: '',
      treatment: '',
      prescription: '',
      notes: ''
    });
    setSelectedRecord(null);
  };

  // Start Consultation from an appointment
  const handleStartConsultation = (appointment) => {
    setFormData({
      patientId: appointment.patientId,
      appointmentId: appointment.id,
      diagnosis: '',
      treatment: '',
      prescription: '',
      notes: `Consultation regarding: ${appointment.notes || 'Routine checkup'}`
    });
    setShowCreateModal(true);
  };

  // Filtering Appointments
  const filteredAppointments = useMemo(() => {
    return appointments.filter(apt => {
      // Status filter
      if (appointmentFilter === 'COMPLETED' && apt.status !== 'COMPLETED') return false;
      if (appointmentFilter === 'CANCELLED' && apt.status !== 'CANCELLED') return false;
      if (appointmentFilter === 'TODAY') {
        const aptDate = apt.appointmentDate ? new Date(apt.appointmentDate).toDateString() : '';
        const today = new Date().toDateString();
        if (aptDate !== today) return false;
      }
      if (appointmentFilter === 'UPCOMING') {
        const aptTime = apt.appointmentDate ? new Date(apt.appointmentDate).getTime() : 0;
        if (aptTime < Date.now() || apt.status === 'COMPLETED' || apt.status === 'CANCELLED') return false;
      }

      // Search Query
      if (appointmentSearchQuery.trim()) {
        const query = appointmentSearchQuery.toLowerCase();
        const pName = getPatientName(apt.patientId).toLowerCase();
        const notes = (apt.notes || '').toLowerCase();
        return pName.includes(query) || notes.includes(query);
      }
      return true;
    });
  }, [appointments, appointmentFilter, appointmentSearchQuery, getPatientName]);

  // Filtering Medical Records
  const filteredRecords = useMemo(() => {
    return medicalRecords.filter(record => {
      const matchesSearch = searchTerm === '' || 
        record.diagnosis?.toLowerCase().includes(searchTerm.toLowerCase()) ||
        record.treatment?.toLowerCase().includes(searchTerm.toLowerCase()) ||
        record.prescription?.toLowerCase().includes(searchTerm.toLowerCase()) ||
        getPatientName(record.patientId).toLowerCase().includes(searchTerm.toLowerCase());
      
      const matchesFilter = filterPatient === '' || String(record.patientId) === filterPatient;
      return matchesSearch && matchesFilter;
    });
  }, [medicalRecords, searchTerm, filterPatient, getPatientName]);

  // Filtering Patients
  const filteredPatients = useMemo(() => {
    if (!patientSearchQuery.trim()) return myPatients;
    const query = patientSearchQuery.toLowerCase();
    return myPatients.filter(p => 
      p.name?.toLowerCase().includes(query) ||
      p.email?.toLowerCase().includes(query) ||
      p.phone?.includes(query) ||
      p.bloodType?.toLowerCase().includes(query)
    );
  }, [myPatients, patientSearchQuery]);

  // Calculations for Stat Cards
  const totalPatientsCount = myPatients.length;
  const totalRecordsCount = medicalRecords.length;
  const todayAppointmentsCount = useMemo(() => {
    const today = new Date().toDateString();
    return appointments.filter(apt => {
      const aptDate = apt.appointmentDate ? new Date(apt.appointmentDate).toDateString() : '';
      return aptDate === today;
    }).length;
  }, [appointments]);
  const completedAppointmentsCount = useMemo(() => {
    return appointments.filter(apt => apt.status === 'COMPLETED').length;
  }, [appointments]);

  if (loading) {
    return (
      <div className="min-h-screen bg-gradient-to-br from-emerald-50 via-white to-teal-50 flex items-center justify-center pt-16">
        <motion.div
          className="text-center"
          initial={{ opacity: 0, scale: 0.9 }}
          animate={{ opacity: 1, scale: 1 }}
        >
          <motion.div
            animate={{ rotate: 360 }}
            transition={{ duration: 1, repeat: Infinity, ease: 'linear' }}
            className="w-16 h-16 border-4 border-emerald-500 border-t-transparent rounded-full mx-auto mb-4"
          />
          <p className="text-gray-600 font-semibold">Synchronizing Clinic Data...</p>
        </motion.div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-gradient-to-br from-emerald-50/50 via-slate-50 to-teal-50/50 pt-24 pb-16 px-4 md:px-8">
      {/* Toast Notification */}
      <AnimatePresence>
        {toastMessage && (
          <motion.div
            initial={{ opacity: 0, y: -20, x: '-50%' }}
            animate={{ opacity: 1, y: 0, x: '-50%' }}
            exit={{ opacity: 0, y: -20, x: '-50%' }}
            className={`fixed top-6 left-1/2 z-50 px-6 py-3 rounded-xl shadow-2xl flex items-center gap-3 text-white font-medium ${
              toastMessage.type === 'error' ? 'bg-rose-600' : 'bg-emerald-600'
            }`}
          >
            {toastMessage.type === 'error' ? <AlertCircle className="w-5 h-5" /> : <CheckCircle className="w-5 h-5" />}
            <span>{toastMessage.message}</span>
          </motion.div>
        )}
      </AnimatePresence>

      <div className="container mx-auto max-w-7xl">
        {/* Header Section */}
        <motion.div 
          initial={{ opacity: 0, y: -20 }} 
          animate={{ opacity: 1, y: 0 }}
          className="mb-8"
        >
          <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-4">
            <div>
              <div className="flex items-center gap-3">
                <div className="p-3 bg-gradient-to-tr from-emerald-600 to-teal-500 rounded-2xl shadow-lg shadow-emerald-500/20 text-white">
                  <Stethoscope className="w-8 h-8" />
                </div>
                <div>
                  <h1 className="text-3xl md:text-4xl font-extrabold text-slate-800 tracking-tight">
                    Dr. {doctorProfile?.name || user?.name || 'Sarah Johnson'}
                  </h1>
                  <p className="text-emerald-700 font-semibold text-sm flex items-center gap-2 mt-0.5">
                    <span>{doctorProfile?.specialization || 'Cardiology Specialist'}</span>
                    <span>•</span>
                    <span className="text-slate-500 font-normal">Department of Clinical Medicine</span>
                  </p>
                </div>
              </div>
            </div>

            <div className="flex items-center gap-3">
              <Button
                variant="outline"
                className="bg-white hover:bg-slate-50 border-slate-200 text-slate-700 shadow-sm flex items-center gap-2"
                onClick={() => {
                  if (!medicalRecords.length) {
                    alert('No clinical records to export.');
                    return;
                  }
                  const csvHeaders = ['Patient Name','Diagnosis','Treatment','Prescription','Notes','Date'];
                  const csvRows = medicalRecords.map(r => [
                    JSON.stringify(getPatientName(r.patientId)),
                    JSON.stringify(r.diagnosis || ''),
                    JSON.stringify(r.treatment || ''),
                    JSON.stringify(r.prescription || ''),
                    JSON.stringify(r.notes || ''),
                    JSON.stringify(r.recordDate || '')
                  ].join(','));
                  const blob = new Blob([[csvHeaders.join(','), ...csvRows].join('\r\n')], { type: 'text/csv' });
                  const url = URL.createObjectURL(blob);
                  const a = document.createElement('a');
                  a.href = url;
                  a.download = `MediWay_Clinical_Records_${new Date().toISOString().split('T')[0]}.csv`;
                  a.click();
                  URL.revokeObjectURL(url);
                }}
              >
                <Download className="w-4 h-4 text-emerald-600" />
                Export CSV Report
              </Button>

              <Button
                className="bg-gradient-to-r from-emerald-600 to-teal-600 hover:from-emerald-700 hover:to-teal-700 text-white shadow-md shadow-emerald-600/20 flex items-center gap-2"
                onClick={() => { resetForm(); setShowCreateModal(true); }}
              >
                <Plus className="w-4 h-4" />
                New Medical Record
              </Button>
            </div>
          </div>
        </motion.div>

        {/* Clickable Interactive Stats Cards */}
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5 mb-8">
          {/* Stat 1: Total Patients */}
          <motion.div
            whileHover={{ y: -4, scale: 1.01 }}
            whileTap={{ scale: 0.98 }}
            onClick={() => setActiveTab('patients')}
            className={`cursor-pointer rounded-2xl p-6 transition-all border shadow-sm ${
              activeTab === 'patients' 
                ? 'bg-gradient-to-br from-emerald-600 to-teal-600 text-white border-emerald-600 shadow-emerald-500/20' 
                : 'bg-white hover:border-emerald-300 border-slate-200/80 text-slate-800'
            }`}
          >
            <div className="flex items-center justify-between mb-3">
              <span className={`text-xs font-bold uppercase tracking-wider ${activeTab === 'patients' ? 'text-emerald-100' : 'text-slate-500'}`}>
                Active Patients
              </span>
              <div className={`p-2.5 rounded-xl ${activeTab === 'patients' ? 'bg-white/20' : 'bg-emerald-50 text-emerald-600'}`}>
                <Users className="w-5 h-5" />
              </div>
            </div>
            <div className="text-3xl font-extrabold tracking-tight mb-1">{totalPatientsCount}</div>
            <div className={`text-xs flex items-center justify-between ${activeTab === 'patients' ? 'text-emerald-100' : 'text-slate-500'}`}>
              <span>Registered in your clinic</span>
              <span className="font-semibold underline flex items-center gap-0.5">Explore <ArrowRight className="w-3 h-3" /></span>
            </div>
          </motion.div>

          {/* Stat 2: Medical Records */}
          <motion.div
            whileHover={{ y: -4, scale: 1.01 }}
            whileTap={{ scale: 0.98 }}
            onClick={() => setActiveTab('records')}
            className={`cursor-pointer rounded-2xl p-6 transition-all border shadow-sm ${
              activeTab === 'records' 
                ? 'bg-gradient-to-br from-emerald-600 to-teal-600 text-white border-emerald-600 shadow-emerald-500/20' 
                : 'bg-white hover:border-emerald-300 border-slate-200/80 text-slate-800'
            }`}
          >
            <div className="flex items-center justify-between mb-3">
              <span className={`text-xs font-bold uppercase tracking-wider ${activeTab === 'records' ? 'text-emerald-100' : 'text-slate-500'}`}>
                Clinical Records
              </span>
              <div className={`p-2.5 rounded-xl ${activeTab === 'records' ? 'bg-white/20' : 'bg-teal-50 text-teal-600'}`}>
                <FileText className="w-5 h-5" />
              </div>
            </div>
            <div className="text-3xl font-extrabold tracking-tight mb-1">{totalRecordsCount}</div>
            <div className={`text-xs flex items-center justify-between ${activeTab === 'records' ? 'text-emerald-100' : 'text-slate-500'}`}>
              <span>Diagnoses & Prescriptions</span>
              <span className="font-semibold underline flex items-center gap-0.5">View all <ArrowRight className="w-3 h-3" /></span>
            </div>
          </motion.div>

          {/* Stat 3: Today's Appointments */}
          <motion.div
            whileHover={{ y: -4, scale: 1.01 }}
            whileTap={{ scale: 0.98 }}
            onClick={() => { setActiveTab('appointments'); setAppointmentFilter('TODAY'); }}
            className={`cursor-pointer rounded-2xl p-6 transition-all border shadow-sm ${
              activeTab === 'appointments' && appointmentFilter === 'TODAY'
                ? 'bg-gradient-to-br from-emerald-600 to-teal-600 text-white border-emerald-600 shadow-emerald-500/20' 
                : 'bg-white hover:border-emerald-300 border-slate-200/80 text-slate-800'
            }`}
          >
            <div className="flex items-center justify-between mb-3">
              <span className={`text-xs font-bold uppercase tracking-wider ${activeTab === 'appointments' && appointmentFilter === 'TODAY' ? 'text-emerald-100' : 'text-slate-500'}`}>
                Today's Schedule
              </span>
              <div className={`p-2.5 rounded-xl ${activeTab === 'appointments' && appointmentFilter === 'TODAY' ? 'bg-white/20' : 'bg-blue-50 text-blue-600'}`}>
                <Calendar className="w-5 h-5" />
              </div>
            </div>
            <div className="text-3xl font-extrabold tracking-tight mb-1">{todayAppointmentsCount}</div>
            <div className={`text-xs flex items-center justify-between ${activeTab === 'appointments' && appointmentFilter === 'TODAY' ? 'text-emerald-100' : 'text-slate-500'}`}>
              <span>Scheduled visits today</span>
              <span className="font-semibold underline flex items-center gap-0.5">Filter today <ArrowRight className="w-3 h-3" /></span>
            </div>
          </motion.div>

          {/* Stat 4: Completed Consultations */}
          <motion.div
            whileHover={{ y: -4, scale: 1.01 }}
            whileTap={{ scale: 0.98 }}
            onClick={() => { setActiveTab('appointments'); setAppointmentFilter('COMPLETED'); }}
            className={`cursor-pointer rounded-2xl p-6 transition-all border shadow-sm ${
              activeTab === 'appointments' && appointmentFilter === 'COMPLETED'
                ? 'bg-gradient-to-br from-emerald-600 to-teal-600 text-white border-emerald-600 shadow-emerald-500/20' 
                : 'bg-white hover:border-emerald-300 border-slate-200/80 text-slate-800'
            }`}
          >
            <div className="flex items-center justify-between mb-3">
              <span className={`text-xs font-bold uppercase tracking-wider ${activeTab === 'appointments' && appointmentFilter === 'COMPLETED' ? 'text-emerald-100' : 'text-slate-500'}`}>
                Completed Visits
              </span>
              <div className={`p-2.5 rounded-xl ${activeTab === 'appointments' && appointmentFilter === 'COMPLETED' ? 'bg-white/20' : 'bg-green-50 text-green-600'}`}>
                <CheckCircle className="w-5 h-5" />
              </div>
            </div>
            <div className="text-3xl font-extrabold tracking-tight mb-1">{completedAppointmentsCount}</div>
            <div className={`text-xs flex items-center justify-between ${activeTab === 'appointments' && appointmentFilter === 'COMPLETED' ? 'text-emerald-100' : 'text-slate-500'}`}>
              <span>Out of {appointments.length} total visits</span>
              <span className="font-semibold underline flex items-center gap-0.5">Filter done <ArrowRight className="w-3 h-3" /></span>
            </div>
          </motion.div>
        </div>

        {/* Tab Navigation Bar */}
        <div className="flex items-center gap-2 border-b border-slate-200 mb-8 overflow-x-auto pb-1">
          <button
            onClick={() => setActiveTab('overview')}
            className={`px-5 py-3 rounded-xl font-semibold text-sm transition-all flex items-center gap-2 whitespace-nowrap ${
              activeTab === 'overview'
                ? 'bg-emerald-600 text-white shadow-md shadow-emerald-600/20'
                : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
            }`}
          >
            <Activity className="w-4 h-4" />
            Clinic Overview
          </button>

          <button
            onClick={() => setActiveTab('appointments')}
            className={`px-5 py-3 rounded-xl font-semibold text-sm transition-all flex items-center gap-2 whitespace-nowrap ${
              activeTab === 'appointments'
                ? 'bg-emerald-600 text-white shadow-md shadow-emerald-600/20'
                : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
            }`}
          >
            <Calendar className="w-4 h-4" />
            Appointments
            <span className={`px-2 py-0.5 text-xs rounded-full font-bold ${
              activeTab === 'appointments' ? 'bg-white/25 text-white' : 'bg-slate-200 text-slate-700'
            }`}>
              {appointments.length}
            </span>
          </button>

          <button
            onClick={() => setActiveTab('patients')}
            className={`px-5 py-3 rounded-xl font-semibold text-sm transition-all flex items-center gap-2 whitespace-nowrap ${
              activeTab === 'patients'
                ? 'bg-emerald-600 text-white shadow-md shadow-emerald-600/20'
                : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
            }`}
          >
            <Users className="w-4 h-4" />
            My Patients
            <span className={`px-2 py-0.5 text-xs rounded-full font-bold ${
              activeTab === 'patients' ? 'bg-white/25 text-white' : 'bg-slate-200 text-slate-700'
            }`}>
              {myPatients.length}
            </span>
          </button>

          <button
            onClick={() => setActiveTab('records')}
            className={`px-5 py-3 rounded-xl font-semibold text-sm transition-all flex items-center gap-2 whitespace-nowrap ${
              activeTab === 'records'
                ? 'bg-emerald-600 text-white shadow-md shadow-emerald-600/20'
                : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
            }`}
          >
            <FileText className="w-4 h-4" />
            Medical Records
            <span className={`px-2 py-0.5 text-xs rounded-full font-bold ${
              activeTab === 'records' ? 'bg-white/25 text-white' : 'bg-slate-200 text-slate-700'
            }`}>
              {medicalRecords.length}
            </span>
          </button>
        </div>

        {/* TAB 1: OVERVIEW & SCHEDULE */}
        {activeTab === 'overview' && (
          <div className="space-y-8">
            {/* Quick Consultation Jump Banner */}
            <div className="bg-gradient-to-r from-emerald-600 to-teal-700 rounded-3xl p-6 md:p-8 text-white shadow-xl flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
              <div className="space-y-2 max-w-2xl">
                <Badge className="bg-white/20 text-white border-0 px-3 py-1 text-xs uppercase tracking-wider font-bold">
                  Cardiology Clinic Live Desk
                </Badge>
                <h2 className="text-2xl md:text-3xl font-bold">
                  Ready for Today's Patient Consultations?
                </h2>
                <p className="text-emerald-100 text-sm md:text-base leading-relaxed">
                  You have <span className="font-bold underline">{todayAppointmentsCount} scheduled patients</span> today. Click on any patient record to view medical history, allergies, or add prescriptions.
                </p>
              </div>

              <div className="flex flex-wrap gap-3">
                <Button
                  onClick={() => { setActiveTab('appointments'); setAppointmentFilter('TODAY'); }}
                  className="bg-white text-emerald-800 hover:bg-emerald-50 font-bold shadow-lg flex items-center gap-2"
                >
                  <Calendar className="w-4 h-4 text-emerald-600" />
                  View Today's Roster
                </Button>
                <Button
                  onClick={() => { resetForm(); setShowCreateModal(true); }}
                  className="bg-emerald-800/80 hover:bg-emerald-900 text-white border border-emerald-400/30 flex items-center gap-2"
                >
                  <Plus className="w-4 h-4" />
                  Fast Record Entry
                </Button>
                <Button
                  onClick={openScheduleModal}
                  className="bg-emerald-800/80 hover:bg-emerald-900 text-white border border-emerald-400/30 flex items-center gap-2"
                >
                  <Clock className="w-4 h-4" />
                  Manage Schedule
                </Button>
              </div>
            </div>

            {/* Split Grid: Today's Appointments & Recent Clinical Records */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-8">
              {/* Left: Next Appointments */}
              <Card className="border border-slate-200/80 shadow-sm rounded-2xl overflow-hidden bg-white">
                <CardHeader className="bg-slate-50/80 border-b border-slate-100 px-6 py-4 flex flex-row items-center justify-between">
                  <CardTitle className="text-lg font-bold text-slate-800 flex items-center gap-2">
                    <Clock className="w-5 h-5 text-emerald-600" />
                    Today & Upcoming Schedule
                  </CardTitle>
                  <Button 
                    variant="ghost" 
                    size="sm" 
                    onClick={() => setActiveTab('appointments')}
                    className="text-xs text-emerald-700 hover:text-emerald-800 font-semibold"
                  >
                    View All ({appointments.length}) →
                  </Button>
                </CardHeader>
                <CardContent className="p-0 divide-y divide-slate-100">
                  {appointments.slice(0, 5).map(apt => {
                    const patient = getPatient(apt.patientId);
                    return (
                      <div key={apt.id} className="p-4 hover:bg-emerald-50/40 transition-colors flex items-center justify-between gap-4">
                        <div 
                          className="flex items-center gap-3 cursor-pointer flex-1"
                          onClick={() => patient && setSelectedPatientForDetail(patient)}
                        >
                          <div className="w-10 h-10 rounded-full bg-gradient-to-tr from-emerald-500 to-teal-400 text-white font-bold flex items-center justify-center text-sm shadow-sm">
                            {patient?.name?.charAt(0) || 'P'}
                          </div>
                          <div>
                            <div className="font-bold text-slate-800 text-sm hover:text-emerald-700 flex items-center gap-1.5">
                              {patient?.name || `Patient #${apt.patientId}`}
                              <Eye className="w-3.5 h-3.5 text-slate-400" />
                            </div>
                            <div className="text-xs text-slate-500 truncate max-w-xs">
                              {apt.notes || 'Routine consultation'}
                            </div>
                          </div>
                        </div>

                        <div className="text-right">
                          <div className="text-xs font-semibold text-slate-700">
                            {apt.appointmentDate ? new Date(apt.appointmentDate).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : 'Time pending'}
                          </div>
                          <Badge className={`text-[10px] px-2 py-0.5 rounded-full font-bold ${
                            apt.status === 'COMPLETED' ? 'bg-emerald-100 text-emerald-800' :
                            apt.status === 'CANCELLED' ? 'bg-slate-200 text-slate-700' :
                            'bg-blue-100 text-blue-800'
                          }`}>
                            {apt.status}
                          </Badge>
                        </div>

                        <div>
                          {apt.status !== 'COMPLETED' ? (
                            <Button
                              size="sm"
                              variant="outline"
                              onClick={() => handleUpdateAppointmentStatus(apt.id, 'COMPLETED')}
                              disabled={statusUpdatingId === apt.id}
                              className="text-xs h-8 border-emerald-300 text-emerald-700 hover:bg-emerald-50"
                              title="Mark as Completed"
                            >
                              <Check className="w-3.5 h-3.5 mr-1" />
                              Done
                            </Button>
                          ) : (
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={() => handleStartConsultation(apt)}
                              className="text-xs h-8 text-slate-500 hover:text-emerald-700"
                            >
                              <FileText className="w-3.5 h-3.5 mr-1" />
                              Record
                            </Button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </CardContent>
              </Card>

              {/* Right: Recent Clinical Records */}
              <Card className="border border-slate-200/80 shadow-sm rounded-2xl overflow-hidden bg-white">
                <CardHeader className="bg-slate-50/80 border-b border-slate-100 px-6 py-4 flex flex-row items-center justify-between">
                  <CardTitle className="text-lg font-bold text-slate-800 flex items-center gap-2">
                    <FileText className="w-5 h-5 text-teal-600" />
                    Recent Clinical Notes
                  </CardTitle>
                  <Button 
                    variant="ghost" 
                    size="sm" 
                    onClick={() => setActiveTab('records')}
                    className="text-xs text-teal-700 hover:text-teal-800 font-semibold"
                  >
                    View All ({medicalRecords.length}) →
                  </Button>
                </CardHeader>
                <CardContent className="p-0 divide-y divide-slate-100">
                  {medicalRecords.slice(0, 5).map(record => (
                    <div 
                      key={record.id} 
                      onClick={() => setSelectedRecordForDetail(record)}
                      className="p-4 hover:bg-teal-50/40 transition-colors cursor-pointer flex items-center justify-between gap-4"
                    >
                      <div className="space-y-1 flex-1">
                        <div className="flex items-center gap-2">
                          <span className="font-bold text-slate-800 text-sm">
                            {getPatientName(record.patientId)}
                          </span>
                          <span className="text-xs text-slate-400">•</span>
                          <span className="text-xs text-slate-500">
                            {record.recordDate ? new Date(record.recordDate).toLocaleDateString() : 'Recent'}
                          </span>
                        </div>
                        <p className="text-xs font-semibold text-emerald-800 line-clamp-1">
                          {record.diagnosis}
                        </p>
                        <p className="text-xs text-slate-500 line-clamp-1">
                          Rx: {record.prescription || 'No active prescription listed'}
                        </p>
                      </div>

                      <div className="p-2 text-slate-400 hover:text-teal-600">
                        <Eye className="w-4 h-4" />
                      </div>
                    </div>
                  ))}
                </CardContent>
              </Card>
            </div>
          </div>
        )}

        {/* TAB 2: INTERACTIVE APPOINTMENTS */}
        {activeTab === 'appointments' && (
          <Card className="border border-slate-200/80 shadow-sm rounded-2xl overflow-hidden bg-white">
            <CardHeader className="bg-slate-50/80 border-b border-slate-100 p-6 flex flex-col md:flex-row md:items-center md:justify-between gap-4">
              <div>
                <CardTitle className="text-xl font-bold text-slate-800 flex items-center gap-2">
                  <Calendar className="w-5 h-5 text-emerald-600" />
                  Appointment Management
                </CardTitle>
                <p className="text-xs text-slate-500 mt-1">
                  Click on any patient name to open their 360° health history, or update visit status directly.
                </p>
              </div>

              {/* Status Filter Pills */}
              <div className="flex flex-wrap items-center gap-1.5 bg-slate-200/60 p-1.5 rounded-xl text-xs font-semibold">
                {['ALL', 'TODAY', 'UPCOMING', 'COMPLETED', 'CANCELLED'].map(filterKey => (
                  <button
                    key={filterKey}
                    onClick={() => setAppointmentFilter(filterKey)}
                    className={`px-3 py-1.5 rounded-lg transition-all ${
                      appointmentFilter === filterKey 
                        ? 'bg-white text-emerald-800 shadow-sm font-bold' 
                        : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    {filterKey}
                  </button>
                ))}
              </div>
            </CardHeader>

            {/* Search Bar */}
            <div className="p-4 bg-slate-50/50 border-b border-slate-100 flex items-center justify-between">
              <div className="relative w-full max-w-md">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                <Input
                  placeholder="Search by patient name or consultation note..."
                  value={appointmentSearchQuery}
                  onChange={(e) => setAppointmentSearchQuery(e.target.value)}
                  className="pl-9 bg-white border-slate-200 rounded-xl text-xs"
                />
              </div>
              <div className="text-xs text-slate-500 font-medium pl-4">
                Showing {filteredAppointments.length} appointments
              </div>
            </div>

            <CardContent className="p-0 overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="bg-slate-50/75 border-b border-slate-200 text-slate-600 text-xs uppercase tracking-wider font-semibold">
                    <th className="py-3.5 px-6">Patient</th>
                    <th className="py-3.5 px-6">Date & Time</th>
                    <th className="py-3.5 px-6">Reason / Note</th>
                    <th className="py-3.5 px-6">Status</th>
                    <th className="py-3.5 px-6 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {filteredAppointments.map(apt => {
                    const patient = getPatient(apt.patientId);
                    const aptDate = apt.appointmentDate ? new Date(apt.appointmentDate) : null;
                    return (
                      <tr key={apt.id} className="hover:bg-emerald-50/30 transition-colors">
                        <td className="py-4 px-6">
                          <div 
                            className="flex items-center gap-3 cursor-pointer group"
                            onClick={() => patient && setSelectedPatientForDetail(patient)}
                          >
                            <div className="w-10 h-10 rounded-full bg-gradient-to-tr from-emerald-600 to-teal-500 text-white font-bold flex items-center justify-center text-sm shadow-sm group-hover:ring-2 group-hover:ring-emerald-400 transition-all">
                              {patient?.name?.charAt(0) || 'P'}
                            </div>
                            <div>
                              <div className="font-bold text-slate-800 group-hover:text-emerald-700 flex items-center gap-1.5">
                                {patient?.name || `Patient #${apt.patientId}`}
                                <Eye className="w-3.5 h-3.5 text-slate-300 group-hover:text-emerald-600 transition-colors" />
                              </div>
                              <div className="text-xs text-slate-400">
                                {patient?.bloodType ? `Blood: ${patient.bloodType} • ` : ''}
                                {patient?.gender || 'Patient'}
                              </div>
                            </div>
                          </div>
                        </td>

                        <td className="py-4 px-6 text-slate-700">
                          <div className="font-medium text-xs text-slate-800">
                            {aptDate ? aptDate.toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric', year: 'numeric' }) : 'Pending'}
                          </div>
                          <div className="text-xs text-slate-500">
                            {aptDate ? aptDate.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '--:--'}
                          </div>
                        </td>

                        <td className="py-4 px-6 text-slate-600 text-xs max-w-xs">
                          <span className="line-clamp-2">{apt.notes || 'Routine consultation'}</span>
                        </td>

                        <td className="py-4 px-6">
                          <Badge className={`text-xs px-2.5 py-1 rounded-full font-bold ${
                            apt.status === 'COMPLETED' ? 'bg-emerald-100 text-emerald-800' :
                            apt.status === 'CANCELLED' ? 'bg-slate-200 text-slate-700' :
                            'bg-blue-100 text-blue-800'
                          }`}>
                            {apt.status}
                          </Badge>
                        </td>

                        <td className="py-4 px-6 text-right">
                          <div className="flex items-center justify-end gap-1.5">
                            {/* Open Patient 360 */}
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={() => patient && setSelectedPatientForDetail(patient)}
                              className="h-8 px-2 text-slate-500 hover:text-emerald-700 hover:bg-emerald-50"
                              title="View Patient Medical Profile"
                            >
                              <User className="w-4 h-4" />
                            </Button>

                            {/* Record Entry */}
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={() => handleStartConsultation(apt)}
                              className="h-8 px-2 text-slate-500 hover:text-teal-700 hover:bg-teal-50"
                              title="Start Consultation / Add Record"
                            >
                              <Stethoscope className="w-4 h-4" />
                            </Button>

                            {/* Mark Complete */}
                            {apt.status !== 'COMPLETED' && (
                              <Button
                                size="sm"
                                variant="outline"
                                onClick={() => handleUpdateAppointmentStatus(apt.id, 'COMPLETED')}
                                disabled={statusUpdatingId === apt.id}
                                className="h-8 text-xs border-emerald-300 text-emerald-700 hover:bg-emerald-50"
                                title="Mark as Completed"
                              >
                                <Check className="w-3.5 h-3.5 mr-1" />
                                Done
                              </Button>
                            )}

                            {/* Cancel */}
                            {apt.status !== 'CANCELLED' && apt.status !== 'COMPLETED' && (
                              <Button
                                size="sm"
                                variant="ghost"
                                onClick={() => handleUpdateAppointmentStatus(apt.id, 'CANCELLED')}
                                disabled={statusUpdatingId === apt.id}
                                className="h-8 px-2 text-slate-400 hover:text-rose-600 hover:bg-rose-50"
                                title="Cancel Appointment"
                              >
                                <XCircle className="w-4 h-4" />
                              </Button>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                  {filteredAppointments.length === 0 && (
                    <tr>
                      <td colSpan={5} className="py-12 text-center text-slate-500 text-sm">
                        No appointments found matching the selected filter.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </CardContent>
          </Card>
        )}

        {/* TAB 3: "MY PATIENTS" DIRECTORY (CLICKABLE 360° VIEW) */}
        {activeTab === 'patients' && (
          <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div>
                <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
                  <Users className="w-5 h-5 text-emerald-600" />
                  Clinic Patient Directory ({myPatients.length})
                </h2>
                <p className="text-xs text-slate-500 mt-1">
                  Click on any patient card to inspect comprehensive vitals, known allergies, chronic medications, and past visits.
                </p>
              </div>

              <div className="relative w-full md:w-80">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                <Input
                  placeholder="Filter by name, phone, or blood group..."
                  value={patientSearchQuery}
                  onChange={(e) => setPatientSearchQuery(e.target.value)}
                  className="pl-9 bg-white border-slate-200 rounded-xl text-xs"
                />
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
              {filteredPatients.map(patient => {
                const patientRecords = medicalRecords.filter(r => r.patientId === patient.id);
                const patientAppointments = appointments.filter(a => a.patientId === patient.id);
                const age = calculateAge(patient.dateOfBirth);

                return (
                  <motion.div
                    key={patient.id}
                    whileHover={{ y: -4 }}
                    className="bg-white rounded-2xl border border-slate-200/80 shadow-sm hover:shadow-md hover:border-emerald-300 transition-all p-5 flex flex-col justify-between"
                  >
                    <div>
                      {/* Top Header */}
                      <div className="flex items-start justify-between gap-3 mb-4">
                        <div className="flex items-center gap-3">
                          <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-emerald-500 to-teal-400 text-white font-bold text-lg flex items-center justify-center shadow-md shadow-emerald-500/20">
                            {patient.name?.charAt(0) || 'P'}
                          </div>
                          <div>
                            <h3 className="font-bold text-slate-900 text-base leading-snug">
                              {patient.name}
                            </h3>
                            <div className="text-xs text-slate-500 flex items-center gap-1.5 mt-0.5">
                              <span>{patient.gender || 'Patient'}</span>
                              {age && <span>• {age} yrs</span>}
                              <span>• ID #{patient.id}</span>
                            </div>
                          </div>
                        </div>

                        {patient.bloodType && (
                          <span className="px-2.5 py-1 bg-rose-50 text-rose-700 text-xs font-black rounded-lg border border-rose-200">
                            {patient.bloodType}
                          </span>
                        )}
                      </div>

                      {/* Clinical Badges */}
                      <div className="space-y-2 mb-4 bg-slate-50/80 p-3 rounded-xl border border-slate-100 text-xs">
                        {patient.allergies && (
                          <div className="flex items-center gap-2 text-rose-800">
                            <ShieldAlert className="w-3.5 h-3.5 flex-shrink-0 text-rose-500" />
                            <span className="truncate font-medium">Allergy: {patient.allergies}</span>
                          </div>
                        )}
                        {patient.medications && (
                          <div className="flex items-center gap-2 text-slate-700">
                            <Pill className="w-3.5 h-3.5 flex-shrink-0 text-emerald-600" />
                            <span className="truncate">Rx: {patient.medications}</span>
                          </div>
                        )}
                        {patient.phone && (
                          <div className="flex items-center gap-2 text-slate-500">
                            <Phone className="w-3.5 h-3.5 flex-shrink-0" />
                            <span>{patient.phone}</span>
                          </div>
                        )}
                      </div>

                      {/* Metrics */}
                      <div className="grid grid-cols-2 gap-2 text-center text-xs mb-4">
                        <div className="bg-emerald-50/50 p-2 rounded-lg border border-emerald-100/60">
                          <span className="block text-slate-500 text-[10px] uppercase font-bold">Total Visits</span>
                          <span className="font-extrabold text-emerald-800 text-sm">{patientAppointments.length}</span>
                        </div>
                        <div className="bg-teal-50/50 p-2 rounded-lg border border-teal-100/60">
                          <span className="block text-slate-500 text-[10px] uppercase font-bold">Records</span>
                          <span className="font-extrabold text-teal-800 text-sm">{patientRecords.length}</span>
                        </div>
                      </div>
                    </div>

                    {/* Actions */}
                    <div className="flex items-center gap-2 pt-2 border-t border-slate-100">
                      <Button
                        size="sm"
                        onClick={() => setSelectedPatientForDetail(patient)}
                        className="flex-1 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold h-9 rounded-xl shadow-sm"
                      >
                        <Eye className="w-3.5 h-3.5 mr-1.5" />
                        Medical History
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={() => {
                          setFormData({
                            patientId: patient.id,
                            appointmentId: '',
                            diagnosis: '',
                            treatment: '',
                            prescription: '',
                            notes: ''
                          });
                          setShowCreateModal(true);
                        }}
                        className="h-9 px-3 border-slate-200 text-slate-700 hover:bg-slate-50 text-xs"
                        title="Add Clinical Record"
                      >
                        <Plus className="w-4 h-4" />
                      </Button>
                    </div>
                  </motion.div>
                );
              })}
            </div>
          </div>
        )}

        {/* TAB 4: CLINICAL MEDICAL RECORDS */}
        {activeTab === 'records' && (
          <Card className="border border-slate-200/80 shadow-sm rounded-2xl overflow-hidden bg-white">
            <CardHeader className="bg-slate-50/80 border-b border-slate-100 p-6 flex flex-col md:flex-row md:items-center md:justify-between gap-4">
              <div>
                <CardTitle className="text-xl font-bold text-slate-800 flex items-center gap-2">
                  <FileText className="w-5 h-5 text-teal-600" />
                  Clinical Diagnoses & Treatment Records
                </CardTitle>
                <p className="text-xs text-slate-500 mt-1">
                  Click on any record row to inspect full clinical notes, treatment guidelines, and prescription dosages.
                </p>
              </div>

              <Button 
                onClick={() => { resetForm(); setShowCreateModal(true); }}
                className="bg-emerald-600 hover:bg-emerald-700 text-white font-semibold text-xs h-10 px-4 rounded-xl flex items-center gap-2 shadow-sm"
              >
                <Plus className="w-4 h-4" />
                Add Clinical Note
              </Button>
            </CardHeader>

            {/* Filter & Search Bar */}
            <div className="p-4 bg-slate-50/50 border-b border-slate-100 flex flex-col md:flex-row gap-3 items-center justify-between">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 w-full md:max-w-xl">
                <div className="relative">
                  <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
                  <Input
                    placeholder="Search diagnosis, prescription, or notes..."
                    value={searchTerm}
                    onChange={(e) => setSearchTerm(e.target.value)}
                    className="pl-9 bg-white border-slate-200 rounded-xl text-xs"
                  />
                </div>
                <Select
                  value={filterPatient}
                  onChange={(e) => setFilterPatient(e.target.value)}
                  className="bg-white border-slate-200 rounded-xl text-xs"
                >
                  <option value="">All Patients</option>
                  {myPatients.map(p => (
                    <option key={p.id} value={String(p.id)}>{p.name}</option>
                  ))}
                </Select>
              </div>

              <div className="text-xs text-slate-500 font-medium">
                {filteredRecords.length} record{filteredRecords.length !== 1 ? 's' : ''} on file
              </div>
            </div>

            <CardContent className="p-0 overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="bg-slate-50/75 border-b border-slate-200 text-slate-600 text-xs uppercase tracking-wider font-semibold">
                    <th className="py-3.5 px-6">Patient</th>
                    <th className="py-3.5 px-6">Diagnosis</th>
                    <th className="py-3.5 px-6">Treatment Plan</th>
                    <th className="py-3.5 px-6">Prescription</th>
                    <th className="py-3.5 px-6">Date</th>
                    <th className="py-3.5 px-6 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {filteredRecords.map(record => (
                    <tr 
                      key={record.id} 
                      className="hover:bg-teal-50/30 transition-colors group cursor-pointer"
                      onClick={() => setSelectedRecordForDetail(record)}
                    >
                      <td className="py-4 px-6">
                        <div className="font-bold text-slate-800 text-xs flex items-center gap-1.5 group-hover:text-teal-700">
                          {getPatientName(record.patientId)}
                          <Eye className="w-3.5 h-3.5 text-slate-300 group-hover:text-teal-600" />
                        </div>
                        <div className="text-[11px] text-slate-400">ID #{record.patientId}</div>
                      </td>

                      <td className="py-4 px-6 max-w-xs">
                        <div className="font-semibold text-slate-800 text-xs truncate">
                          {record.diagnosis}
                        </div>
                      </td>

                      <td className="py-4 px-6 max-w-xs text-slate-600 text-xs truncate">
                        {record.treatment || 'Standard clinical guidance'}
                      </td>

                      <td className="py-4 px-6 max-w-xs text-slate-600 text-xs truncate">
                        {record.prescription ? (
                          <span className="bg-emerald-50 text-emerald-800 px-2 py-0.5 rounded font-medium border border-emerald-200/60">
                            {record.prescription}
                          </span>
                        ) : (
                          <span className="text-slate-400 italic">None</span>
                        )}
                      </td>

                      <td className="py-4 px-6 text-slate-500 text-xs whitespace-nowrap">
                        {record.recordDate ? new Date(record.recordDate).toLocaleDateString() : 'Recent'}
                      </td>

                      <td className="py-4 px-6 text-right" onClick={(e) => e.stopPropagation()}>
                        <div className="flex items-center justify-end gap-1">
                          <Button
                            size="sm"
                            variant="ghost"
                            onClick={() => setSelectedRecordForDetail(record)}
                            className="h-8 w-8 p-0 text-slate-400 hover:text-teal-700 hover:bg-teal-50"
                            title="View Full Clinical Note"
                          >
                            <Eye className="w-4 h-4" />
                          </Button>
                          <Button
                            size="sm"
                            variant="ghost"
                            onClick={() => openEditModal(record)}
                            className="h-8 w-8 p-0 text-slate-400 hover:text-blue-600 hover:bg-blue-50"
                            title="Edit"
                          >
                            <Edit className="w-4 h-4" />
                          </Button>
                          <Button
                            size="sm"
                            variant="ghost"
                            onClick={() => handleDeleteRecord(record.id)}
                            className="h-8 w-8 p-0 text-slate-400 hover:text-rose-600 hover:bg-rose-50"
                            title="Delete"
                          >
                            <Trash2 className="w-4 h-4" />
                          </Button>
                        </div>
                      </td>
                    </tr>
                  ))}
                  {filteredRecords.length === 0 && (
                    <tr>
                      <td colSpan={6} className="py-12 text-center text-slate-500 text-sm">
                        No medical records match your query.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </CardContent>
          </Card>
        )}

        {/* MODAL 1: PATIENT 360° PROFILE VIEW */}
        <AnimatePresence>
          {selectedPatientForDetail && (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="fixed inset-0 bg-slate-900/60 backdrop-blur-sm z-50 flex items-center justify-center p-4"
              onClick={() => setSelectedPatientForDetail(null)}
            >
              <motion.div
                initial={{ scale: 0.95, y: 15 }}
                animate={{ scale: 1, y: 0 }}
                exit={{ scale: 0.95, y: 15 }}
                className="bg-white rounded-3xl shadow-2xl max-w-3xl w-full max-h-[90vh] overflow-hidden flex flex-col"
                onClick={(e) => e.stopPropagation()}
              >
                {/* Header */}
                <div className="bg-gradient-to-r from-emerald-600 to-teal-700 text-white p-6 relative">
                  <button
                    onClick={() => setSelectedPatientForDetail(null)}
                    className="absolute top-5 right-5 p-2 rounded-full hover:bg-white/20 transition-colors"
                  >
                    <X className="w-5 h-5" />
                  </button>

                  <div className="flex items-center gap-4">
                    <div className="w-16 h-16 rounded-2xl bg-white/20 text-white text-2xl font-black flex items-center justify-center shadow-lg">
                      {selectedPatientForDetail.name?.charAt(0) || 'P'}
                    </div>
                    <div>
                      <h2 className="text-2xl font-bold">{selectedPatientForDetail.name}</h2>
                      <p className="text-emerald-100 text-sm">
                        Patient #{selectedPatientForDetail.id} • {selectedPatientForDetail.gender} • {calculateAge(selectedPatientForDetail.dateOfBirth)} years old
                      </p>
                    </div>
                  </div>
                </div>

                {/* Body Content */}
                <div className="p-6 overflow-y-auto space-y-6 flex-1 text-sm">
                  {/* Critical Safety & Vitals Grid */}
                  <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
                    <div className="bg-slate-50 p-3 rounded-2xl border border-slate-100">
                      <span className="text-[10px] uppercase font-bold text-slate-400 block">Blood Group</span>
                      <span className="text-base font-black text-rose-600">
                        {selectedPatientForDetail.bloodType || 'Not tested'}
                      </span>
                    </div>

                    <div className="bg-slate-50 p-3 rounded-2xl border border-slate-100">
                      <span className="text-[10px] uppercase font-bold text-slate-400 block">Contact Phone</span>
                      <span className="text-xs font-semibold text-slate-800">
                        {selectedPatientForDetail.phone || 'N/A'}
                      </span>
                    </div>

                    <div className="bg-slate-50 p-3 rounded-2xl border border-slate-100">
                      <span className="text-[10px] uppercase font-bold text-slate-400 block">Emergency Contact</span>
                      <span className="text-xs font-semibold text-slate-800 truncate block">
                        {selectedPatientForDetail.emergencyContact || 'None on file'}
                      </span>
                    </div>

                    <div className="bg-slate-50 p-3 rounded-2xl border border-slate-100">
                      <span className="text-[10px] uppercase font-bold text-slate-400 block">Emergency Phone</span>
                      <span className="text-xs font-semibold text-slate-800">
                        {selectedPatientForDetail.emergencyPhone || 'N/A'}
                      </span>
                    </div>
                  </div>

                  {/* Medical Alerts (Allergies & Current Medications) */}
                  <div className="space-y-3">
                    <div className="bg-rose-50 border border-rose-200 p-3.5 rounded-2xl flex items-start gap-3">
                      <ShieldAlert className="w-5 h-5 text-rose-600 flex-shrink-0 mt-0.5" />
                      <div>
                        <div className="font-bold text-rose-900 text-xs uppercase tracking-wider">Allergies & Sensitivities</div>
                        <div className="text-rose-800 font-medium mt-0.5">
                          {selectedPatientForDetail.allergies || 'No known allergies reported.'}
                        </div>
                      </div>
                    </div>

                    <div className="bg-emerald-50 border border-emerald-200 p-3.5 rounded-2xl flex items-start gap-3">
                      <Pill className="w-5 h-5 text-emerald-600 flex-shrink-0 mt-0.5" />
                      <div>
                        <div className="font-bold text-emerald-900 text-xs uppercase tracking-wider">Active Chronic Medications</div>
                        <div className="text-emerald-800 font-medium mt-0.5">
                          {selectedPatientForDetail.medications || 'No continuous daily medications documented.'}
                        </div>
                      </div>
                    </div>
                  </div>

                  {/* Clinical Records History for This Patient */}
                  <div>
                    <h3 className="font-bold text-slate-900 text-base mb-3 flex items-center gap-2">
                      <FileText className="w-4 h-4 text-emerald-600" />
                      Consultation History & Diagnoses
                    </h3>

                    {medicalRecords.filter(r => r.patientId === selectedPatientForDetail.id).length > 0 ? (
                      <div className="space-y-3">
                        {medicalRecords
                          .filter(r => r.patientId === selectedPatientForDetail.id)
                          .map(rec => (
                            <div 
                              key={rec.id}
                              onClick={() => { setSelectedRecordForDetail(rec); }}
                              className="p-4 bg-slate-50 hover:bg-emerald-50/50 rounded-2xl border border-slate-200/80 cursor-pointer transition-all space-y-1.5"
                            >
                              <div className="flex items-center justify-between">
                                <span className="font-bold text-slate-800 text-sm">{rec.diagnosis}</span>
                                <span className="text-xs text-slate-400">
                                  {rec.recordDate ? new Date(rec.recordDate).toLocaleDateString() : 'Recent'}
                                </span>
                              </div>
                              <p className="text-xs text-slate-600"><strong>Treatment:</strong> {rec.treatment || 'Standard management'}</p>
                              {rec.prescription && (
                                <p className="text-xs text-emerald-800"><strong>Rx:</strong> {rec.prescription}</p>
                              )}
                            </div>
                          ))}
                      </div>
                    ) : (
                      <div className="text-center py-6 bg-slate-50 rounded-2xl border border-slate-100 text-slate-500 text-xs">
                        No previous medical records found for this patient.
                      </div>
                    )}
                  </div>
                </div>

                {/* Footer Actions */}
                <div className="p-4 bg-slate-50 border-t border-slate-100 flex items-center justify-between">
                  <Button
                    variant="outline"
                    onClick={() => setSelectedPatientForDetail(null)}
                    className="border-slate-200 text-slate-600 text-xs"
                  >
                    Close Profile
                  </Button>

                  <Button
                    onClick={() => {
                      setFormData({
                        patientId: selectedPatientForDetail.id,
                        appointmentId: '',
                        diagnosis: '',
                        treatment: '',
                        prescription: '',
                        notes: ''
                      });
                      setSelectedPatientForDetail(null);
                      setShowCreateModal(true);
                    }}
                    className="bg-emerald-600 hover:bg-emerald-700 text-white font-semibold text-xs flex items-center gap-1.5 shadow-sm"
                  >
                    <Plus className="w-4 h-4" />
                    New Record for {selectedPatientForDetail.name?.split(' ')[0]}
                  </Button>
                </div>
              </motion.div>
            </motion.div>
          )}
        </AnimatePresence>

        {/* MODAL 2: CLINICAL RECORD DETAILS (INFORMATIVE REPORT VIEW) */}
        <AnimatePresence>
          {selectedRecordForDetail && (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="fixed inset-0 bg-slate-900/60 backdrop-blur-sm z-50 flex items-center justify-center p-4"
              onClick={() => setSelectedRecordForDetail(null)}
            >
              <motion.div
                initial={{ scale: 0.95, y: 15 }}
                animate={{ scale: 1, y: 0 }}
                exit={{ scale: 0.95, y: 15 }}
                className="bg-white rounded-3xl shadow-2xl max-w-2xl w-full max-h-[90vh] overflow-hidden flex flex-col"
                onClick={(e) => e.stopPropagation()}
              >
                {/* Clinic Header */}
                <div className="bg-slate-900 text-white p-6 relative">
                  <button
                    onClick={() => setSelectedRecordForDetail(null)}
                    className="absolute top-5 right-5 p-2 rounded-full hover:bg-white/20 transition-colors"
                  >
                    <X className="w-5 h-5" />
                  </button>

                  <div className="flex items-center gap-3 mb-2">
                    <Heart className="w-6 h-6 text-emerald-400" />
                    <span className="text-xs uppercase font-bold tracking-widest text-emerald-400">
                      Official Clinical Consultation Note
                    </span>
                  </div>
                  <h2 className="text-xl font-bold text-white">
                    {selectedRecordForDetail.diagnosis}
                  </h2>
                  <p className="text-xs text-slate-300 mt-1">
                    Patient: <span className="font-semibold text-white">{getPatientName(selectedRecordForDetail.patientId)}</span> • Record Date: {selectedRecordForDetail.recordDate ? new Date(selectedRecordForDetail.recordDate).toLocaleString() : 'N/A'}
                  </p>
                </div>

                {/* Printable Note Body */}
                <div className="p-6 overflow-y-auto space-y-5 flex-1 text-sm bg-white">
                  {/* Diagnosis Card */}
                  <div className="bg-emerald-50/60 p-4 rounded-2xl border border-emerald-100">
                    <span className="text-xs font-bold text-emerald-900 uppercase tracking-wider block mb-1">
                      Clinical Impression & Diagnosis
                    </span>
                    <p className="text-slate-800 font-semibold leading-relaxed">
                      {selectedRecordForDetail.diagnosis}
                    </p>
                  </div>

                  {/* Treatment Plan */}
                  <div className="bg-slate-50 p-4 rounded-2xl border border-slate-100">
                    <span className="text-xs font-bold text-slate-700 uppercase tracking-wider block mb-1">
                      Treatment Plan & Recommendations
                    </span>
                    <p className="text-slate-700 leading-relaxed whitespace-pre-line">
                      {selectedRecordForDetail.treatment || 'Standard clinical lifestyle modifications and surveillance.'}
                    </p>
                  </div>

                  {/* Prescriptions */}
                  <div className="bg-blue-50/60 p-4 rounded-2xl border border-blue-100">
                    <div className="flex items-center gap-2 mb-2">
                      <Pill className="w-4 h-4 text-blue-600" />
                      <span className="text-xs font-bold text-blue-900 uppercase tracking-wider">
                        Prescription & Dosage Guidance (Rx)
                      </span>
                    </div>
                    <p className="text-slate-800 font-mono text-xs bg-white p-3 rounded-xl border border-blue-200">
                      {selectedRecordForDetail.prescription || 'No active pharmaceutical prescription issued.'}
                    </p>
                  </div>

                  {/* Physician Notes */}
                  {selectedRecordForDetail.notes && (
                    <div className="bg-slate-50 p-4 rounded-2xl border border-slate-100">
                      <span className="text-xs font-bold text-slate-700 uppercase tracking-wider block mb-1">
                        Physician Confidential Clinical Notes
                      </span>
                      <p className="text-slate-600 text-xs leading-relaxed italic">
                        "{selectedRecordForDetail.notes}"
                      </p>
                    </div>
                  )}
                </div>

                {/* Footer */}
                <div className="p-4 bg-slate-50 border-t border-slate-100 flex items-center justify-between">
                  <Button
                    variant="outline"
                    onClick={() => window.print()}
                    className="border-slate-300 text-slate-700 text-xs flex items-center gap-1.5"
                  >
                    <Printer className="w-4 h-4" />
                    Print Clinical Note
                  </Button>

                  <div className="flex items-center gap-2">
                    <Button
                      variant="ghost"
                      onClick={() => {
                        const rec = selectedRecordForDetail;
                        setSelectedRecordForDetail(null);
                        openEditModal(rec);
                      }}
                      className="text-xs text-blue-600 hover:bg-blue-50"
                    >
                      <Edit className="w-3.5 h-3.5 mr-1" />
                      Edit Note
                    </Button>
                    <Button
                      onClick={() => setSelectedRecordForDetail(null)}
                      className="bg-slate-800 hover:bg-slate-900 text-white text-xs px-5"
                    >
                      Done
                    </Button>
                  </div>
                </div>
              </motion.div>
            </motion.div>
          )}
        </AnimatePresence>

        {/* MODAL 3: CREATE MEDICAL RECORD */}
        <AnimatePresence>
          {showCreateModal && (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="fixed inset-0 bg-slate-900/60 backdrop-blur-sm z-50 flex items-center justify-center p-4"
              onClick={() => { setShowCreateModal(false); resetForm(); }}
            >
              <motion.div
                initial={{ scale: 0.95, y: 15 }}
                animate={{ scale: 1, y: 0 }}
                exit={{ scale: 0.95, y: 15 }}
                className="bg-white rounded-3xl shadow-2xl max-w-2xl w-full max-h-[90vh] overflow-hidden flex flex-col"
                onClick={(e) => e.stopPropagation()}
              >
                <div className="bg-gradient-to-r from-emerald-600 to-teal-700 text-white p-6 flex items-center justify-between">
                  <div>
                    <h2 className="text-xl font-bold">New Clinical Record</h2>
                    <p className="text-xs text-emerald-100 mt-0.5">Document patient consultation, treatment plan, and prescription.</p>
                  </div>
                  <button
                    onClick={() => { setShowCreateModal(false); resetForm(); }}
                    className="p-2 rounded-full hover:bg-white/20 transition-colors"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>

                <form onSubmit={handleCreateRecord} className="p-6 overflow-y-auto space-y-4 flex-1 text-sm">
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                      <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                        Patient <span className="text-rose-500">*</span>
                      </label>
                      <Select
                        value={formData.patientId}
                        onChange={(e) => setFormData({ ...formData, patientId: e.target.value })}
                        required
                        className="rounded-xl border-slate-200 text-xs"
                      >
                        <option value="">Select Patient...</option>
                        {myPatients.map(p => (
                          <option key={p.id} value={p.id}>{p.name} (ID: {p.id})</option>
                        ))}
                      </Select>
                    </div>

                    <div>
                      <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                        Linked Appointment <span className="text-slate-400 font-normal">(Optional)</span>
                      </label>
                      <Select
                        value={formData.appointmentId}
                        onChange={(e) => setFormData({ ...formData, appointmentId: e.target.value })}
                        className="rounded-xl border-slate-200 text-xs"
                      >
                        <option value="">No specific appointment</option>
                        {appointments.map(a => (
                          <option key={a.id} value={a.id}>
                            Visit #{a.id} - {getPatientName(a.patientId)} ({a.appointmentDate ? new Date(a.appointmentDate).toLocaleDateString() : ''})
                          </option>
                        ))}
                      </Select>
                    </div>
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Diagnosis / Clinical Finding <span className="text-rose-500">*</span>
                    </label>
                    <Input
                      placeholder="e.g. Essential Hypertension Stage 1, Sinus Arrhythmia..."
                      value={formData.diagnosis}
                      onChange={(e) => setFormData({ ...formData, diagnosis: e.target.value })}
                      required
                      className="rounded-xl border-slate-200 text-xs font-medium"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Treatment Plan & Clinical Protocol
                    </label>
                    <textarea
                      placeholder="e.g. Low sodium diet, 30 min aerobic walk 4x/week, follow-up in 3 months..."
                      value={formData.treatment}
                      onChange={(e) => setFormData({ ...formData, treatment: e.target.value })}
                      rows={2}
                      className="w-full p-3 rounded-xl border border-slate-200 text-xs focus:ring-2 focus:ring-emerald-500 outline-none resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Prescription & Dosage Guidance (Rx)
                    </label>
                    <textarea
                      placeholder="e.g. Lisinopril 10mg PO once daily in morning; Omega-3 1g daily with food..."
                      value={formData.prescription}
                      onChange={(e) => setFormData({ ...formData, prescription: e.target.value })}
                      rows={2}
                      className="w-full p-3 rounded-xl border border-slate-200 text-xs focus:ring-2 focus:ring-emerald-500 outline-none font-mono resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Confidential Clinical Notes
                    </label>
                    <textarea
                      placeholder="Physician observation, lab values, response to previous treatment..."
                      value={formData.notes}
                      onChange={(e) => setFormData({ ...formData, notes: e.target.value })}
                      rows={2}
                      className="w-full p-3 rounded-xl border border-slate-200 text-xs focus:ring-2 focus:ring-emerald-500 outline-none resize-none"
                    />
                  </div>

                  <div className="pt-4 border-t border-slate-100 flex items-center justify-end gap-2">
                    <Button
                      type="button"
                      variant="outline"
                      onClick={() => { setShowCreateModal(false); resetForm(); }}
                      className="text-xs border-slate-200"
                    >
                      Cancel
                    </Button>
                    <Button
                      type="submit"
                      className="bg-emerald-600 hover:bg-emerald-700 text-white font-semibold text-xs px-5 shadow-sm"
                    >
                      <Save className="w-4 h-4 mr-1.5" />
                      Save Record
                    </Button>
                  </div>
                </form>
              </motion.div>
            </motion.div>
          )}
        </AnimatePresence>

        {/* MODAL 4: EDIT MEDICAL RECORD */}
        <AnimatePresence>
          {showEditModal && selectedRecord && (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="fixed inset-0 bg-slate-900/60 backdrop-blur-sm z-50 flex items-center justify-center p-4"
              onClick={() => { setShowEditModal(false); resetForm(); }}
            >
              <motion.div
                initial={{ scale: 0.95, y: 15 }}
                animate={{ scale: 1, y: 0 }}
                exit={{ scale: 0.95, y: 15 }}
                className="bg-white rounded-3xl shadow-2xl max-w-2xl w-full max-h-[90vh] overflow-hidden flex flex-col"
                onClick={(e) => e.stopPropagation()}
              >
                <div className="bg-slate-900 text-white p-6 flex items-center justify-between">
                  <div>
                    <h2 className="text-xl font-bold">Edit Clinical Note</h2>
                    <p className="text-xs text-slate-400 mt-0.5">Patient: {getPatientName(selectedRecord.patientId)}</p>
                  </div>
                  <button
                    onClick={() => { setShowEditModal(false); resetForm(); }}
                    className="p-2 rounded-full hover:bg-white/20 transition-colors"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>

                <form onSubmit={handleEditRecord} className="p-6 overflow-y-auto space-y-4 flex-1 text-sm">
                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Diagnosis
                    </label>
                    <Input
                      value={formData.diagnosis}
                      onChange={(e) => setFormData({ ...formData, diagnosis: e.target.value })}
                      required
                      className="rounded-xl border-slate-200 text-xs font-medium"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Treatment Plan
                    </label>
                    <textarea
                      value={formData.treatment}
                      onChange={(e) => setFormData({ ...formData, treatment: e.target.value })}
                      rows={2}
                      className="w-full p-3 rounded-xl border border-slate-200 text-xs focus:ring-2 focus:ring-emerald-500 outline-none resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Prescription
                    </label>
                    <textarea
                      value={formData.prescription}
                      onChange={(e) => setFormData({ ...formData, prescription: e.target.value })}
                      rows={2}
                      className="w-full p-3 rounded-xl border border-slate-200 text-xs focus:ring-2 focus:ring-emerald-500 outline-none font-mono resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Physician Notes
                    </label>
                    <textarea
                      value={formData.notes}
                      onChange={(e) => setFormData({ ...formData, notes: e.target.value })}
                      rows={2}
                      className="w-full p-3 rounded-xl border border-slate-200 text-xs focus:ring-2 focus:ring-emerald-500 outline-none resize-none"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                      Correction Reason (audit history)
                    </label>
                    <Input
                      value={formData.correctionReason}
                      onChange={(e) => setFormData({ ...formData, correctionReason: e.target.value })}
                      placeholder="e.g., Updated after diagnostic review"
                      className="text-xs"
                    />
                  </div>

                  <div className="pt-4 border-t border-slate-100 flex items-center justify-end gap-2">
                    <Button
                      type="button"
                      variant="outline"
                      onClick={() => { setShowEditModal(false); resetForm(); }}
                      className="text-xs border-slate-200"
                    >
                      Cancel
                    </Button>
                    <Button
                      type="submit"
                      className="bg-emerald-600 hover:bg-emerald-700 text-white font-semibold text-xs px-5"
                    >
                      <Save className="w-4 h-4 mr-1.5" />
                      Update Note
                    </Button>
                  </div>
                </form>
              </motion.div>
            </motion.div>
          )}
        </AnimatePresence>

        {showScheduleModal && (
          <div className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4">
            <div className="bg-white rounded-2xl shadow-2xl max-w-2xl w-full overflow-hidden border border-slate-200">
              <div className="px-6 py-4 bg-slate-50 border-b border-slate-200 flex items-center justify-between">
                <div>
                  <h3 className="text-lg font-bold text-slate-900">Weekly Clinic Availability</h3>
                  <p className="text-xs text-slate-500">Clinic timezone: {clinicTimezone}</p>
                </div>
                <Button variant="ghost" size="sm" onClick={() => setShowScheduleModal(false)}>
                  <X className="w-4 h-4" />
                </Button>
              </div>
              <form onSubmit={handleSaveSchedule} className="p-6 space-y-3 max-h-[75vh] overflow-y-auto">
                {scheduleRules.map((rule, idx) => (
                  <div key={rule.dayOfWeek} className="grid grid-cols-12 gap-2 items-center p-2 rounded-xl border border-slate-200 text-xs">
                    <label className="col-span-3 flex items-center gap-2 font-semibold text-slate-700">
                      <input
                        type="checkbox"
                        checked={Boolean(rule.active)}
                        onChange={(e) => setScheduleRules(prev => prev.map((r, i) => i === idx ? { ...r, active: e.target.checked } : r))}
                      />
                      {rule.dayOfWeek}
                    </label>
                    <input
                      type="time"
                      value={rule.startTime}
                      disabled={!rule.active}
                      onChange={(e) => setScheduleRules(prev => prev.map((r, i) => i === idx ? { ...r, startTime: e.target.value } : r))}
                      className="col-span-3 px-2 py-1 border border-slate-200 rounded"
                    />
                    <input
                      type="time"
                      value={rule.endTime}
                      disabled={!rule.active}
                      onChange={(e) => setScheduleRules(prev => prev.map((r, i) => i === idx ? { ...r, endTime: e.target.value } : r))}
                      className="col-span-3 px-2 py-1 border border-slate-200 rounded"
                    />
                    <select
                      value={rule.slotDurationMinutes}
                      disabled={!rule.active}
                      onChange={(e) => setScheduleRules(prev => prev.map((r, i) => i === idx ? { ...r, slotDurationMinutes: Number(e.target.value) } : r))}
                      className="col-span-3 px-2 py-1 border border-slate-200 rounded"
                    >
                      {[15, 20, 30, 45, 60].map(mins => (
                        <option key={mins} value={mins}>{mins} min</option>
                      ))}
                    </select>
                  </div>
                ))}
                <div className="pt-4 border-t border-slate-100 flex justify-end gap-2">
                  <Button type="button" variant="outline" onClick={() => setShowScheduleModal(false)}>Cancel</Button>
                  <Button type="submit" disabled={savingSchedule} className="bg-emerald-600 hover:bg-emerald-700 text-white">
                    {savingSchedule ? 'Saving...' : 'Save Schedule'}
                  </Button>
                </div>
              </form>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default DoctorDashboard;
