import React, { useState, useEffect, useCallback } from 'react';
import { motion } from 'framer-motion';
import { useNavigate } from 'react-router-dom';
import { Calendar, Clock, CheckCircle, ArrowLeft, DollarSign, User, RefreshCw, AlertTriangle } from 'lucide-react';
import { Card, CardHeader, CardTitle, CardContent } from '../components/ui/card';
import { Button } from '../components/ui/button';
import { Input } from '../components/ui/input';
import { useAuth } from '../hooks/useAuth';
import api from '../api/api';
import { endpoints } from '../api/endpoints';

function createIdempotencyKey() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `book-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

const BookAppointment = () => {
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();
  const [loading, setLoading] = useState(false);
  const [slotsLoading, setSlotsLoading] = useState(false);
  const [doctors, setDoctors] = useState([]);
  const [selectedDoctor, setSelectedDoctor] = useState(null);
  const [slots, setSlots] = useState([]);
  const [slotMeta, setSlotMeta] = useState({ clinicTimezone: 'UTC', slotDurationMinutes: 30, doctorAvailable: true });
  const [idempotencyKey, setIdempotencyKey] = useState(createIdempotencyKey);
  const [success, setSuccess] = useState(false);
  const [error, setError] = useState(null);

  const [formData, setFormData] = useState({
    doctorId: '',
    appointmentDate: '',
    appointmentTime: '',
    reason: '',
  });

  useEffect(() => {
    fetchDoctors();
  }, []);

  useEffect(() => {
    if (!isAuthenticated) {
      navigate('/login');
    }
  }, [isAuthenticated, navigate]);

  const fetchDoctors = async () => {
    try {
      const response = await api.get(endpoints.getDoctors);
      setDoctors(response.data);
    } catch (err) {
      console.error('Error fetching doctors:', err);
      setError('Failed to load doctors. Please refresh the page.');
    }
  };

  const fetchAvailableSlots = useCallback(async (doctorId, date) => {
    if (!doctorId || !date) {
      setSlots([]);
      return;
    }
    setSlotsLoading(true);
    try {
      const response = await api.get(endpoints.getAvailableSlots, {
        params: { doctorId, date }
      });
      setSlots(response.data.slots || []);
      setSlotMeta({
        clinicTimezone: response.data.clinicTimezone || 'UTC',
        slotDurationMinutes: response.data.slotDurationMinutes || 30,
        doctorAvailable: response.data.doctorAvailable !== false,
      });
    } catch (err) {
      console.error('Error fetching available slots:', err);
      setSlots([]);
      setError(err.response?.data?.message || 'Failed to load available slots for the selected date.');
    } finally {
      setSlotsLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchAvailableSlots(formData.doctorId, formData.appointmentDate);
  }, [formData.doctorId, formData.appointmentDate, fetchAvailableSlots]);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setError(null);
    setIdempotencyKey(createIdempotencyKey());
    setFormData(prev => ({
      ...prev,
      [name]: value,
      ...(name === 'doctorId' || name === 'appointmentDate' ? { appointmentTime: '' } : {}),
    }));

    if (name === 'doctorId') {
      const doctor = doctors.find(d => String(d.doctorId) === value);
      setSelectedDoctor(doctor || null);
    }
  };

  const selectSlot = (startTime) => {
    setError(null);
    setIdempotencyKey(createIdempotencyKey());
    setFormData(prev => ({ ...prev, appointmentTime: startTime }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setLoading(true);
    setError(null);

    try {
      const requestData = {
        doctorId: Number(formData.doctorId),
        appointmentDate: formData.appointmentDate,
        appointmentTime: formData.appointmentTime,
        reason: formData.reason,
        idempotencyKey,
      };

      const resp = await api.post(endpoints.createAppointment, requestData, {
        headers: { 'Idempotency-Key': idempotencyKey },
      });
      console.debug('Create appointment response:', resp.status, resp.data);

      setSuccess(true);
      setTimeout(() => {
        navigate('/appointments');
      }, 2000);
    } catch (err) {
      console.error('Error booking appointment:', err);
      const conflictData = err.response?.data;
      if (err.response?.status === 409) {
        setError(conflictData?.message || 'That slot was just reserved. Please select another available time.');
        setFormData(prev => ({ ...prev, appointmentTime: '' }));
        setIdempotencyKey(createIdempotencyKey());
        await fetchAvailableSlots(formData.doctorId, formData.appointmentDate);
      } else {
        setError(conflictData?.message || err.message || 'Failed to book appointment. Please try again.');
      }
    } finally {
      setLoading(false);
    }
  };

  const groupedDoctors = doctors.reduce((acc, doctor) => {
    if (!acc[doctor.specialization]) {
      acc[doctor.specialization] = [];
    }
    acc[doctor.specialization].push(doctor);
    return acc;
  }, {});

  const bookableCount = slots.filter(s => s.bookable).length;

  if (success) {
    return (
      <div className="min-h-screen bg-gray-50 flex items-center justify-center pt-16">
        <motion.div
          initial={{ scale: 0 }}
          animate={{ scale: 1 }}
          className="text-center"
        >
          <div className="w-24 h-24 bg-green-100 rounded-full flex items-center justify-center mx-auto mb-4">
            <CheckCircle className="w-16 h-16 text-green-600" />
          </div>
          <h2 className="text-3xl font-bold text-gray-800 mb-2">Appointment Booked!</h2>
          <p className="text-gray-600">Redirecting to appointments...</p>
        </motion.div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-gray-50 pt-24 pb-12 px-4">
      <div className="container mx-auto max-w-4xl">
        <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }}>
          <Button
            onClick={() => navigate('/appointments')}
            variant="ghost"
            className="mb-6"
          >
            <ArrowLeft className="w-5 h-5 mr-2" />
            Back to Appointments
          </Button>

          <h1 className="text-4xl font-bold text-gray-800 mb-2">Book an Appointment</h1>
          <p className="text-gray-600 mb-8">Schedule your consultation using live clinic slot availability</p>

          {error && (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              className="mb-6 p-4 bg-red-50 border border-red-200 rounded-lg text-red-700 flex items-start gap-2"
            >
              <AlertTriangle className="w-5 h-5 mt-0.5 shrink-0" />
              <span>{error}</span>
            </motion.div>
          )}

          <Card>
            <CardHeader>
              <CardTitle>Appointment Details</CardTitle>
            </CardHeader>
            <CardContent>
              <form onSubmit={handleSubmit} className="space-y-6">
                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-2">
                    <User className="w-4 h-4 inline mr-2" />
                    Select Doctor
                  </label>
                  <select
                    name="doctorId"
                    value={formData.doctorId}
                    onChange={handleChange}
                    required
                    className="w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-[#4CAF50] focus:border-transparent"
                  >
                    <option value="">Choose a doctor...</option>
                    {Object.entries(groupedDoctors).map(([specialization, specDoctors]) => (
                      <optgroup key={specialization} label={specialization}>
                        {specDoctors.map(doctor => (
                          <option key={doctor.doctorId} value={doctor.doctorId}>
                            {doctor.name} - ${doctor.consultationFee?.toFixed(2)}
                          </option>
                        ))}
                      </optgroup>
                    ))}
                  </select>
                </div>

                {selectedDoctor && (
                  <motion.div
                    initial={{ opacity: 0, height: 0 }}
                    animate={{ opacity: 1, height: 'auto' }}
                    className="p-4 bg-blue-50 rounded-lg"
                  >
                    <h3 className="font-semibold text-gray-800 mb-2">{selectedDoctor.name}</h3>
                    <p className="text-sm text-gray-600">Specialization: {selectedDoctor.specialization}</p>
                    <p className="text-sm text-gray-600">
                      Status: {selectedDoctor.available ? 'Accepting appointments' : 'Currently unavailable'}
                    </p>
                    <p className="text-sm font-semibold text-green-600 mt-2">
                      <DollarSign className="w-4 h-4 inline" />
                      Consultation Fee: ${selectedDoctor.consultationFee?.toFixed(2)}
                    </p>
                  </motion.div>
                )}

                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-2">
                    <Calendar className="w-4 h-4 inline mr-2" />
                    Appointment Date ({slotMeta.clinicTimezone})
                  </label>
                  <Input
                    type="date"
                    name="appointmentDate"
                    value={formData.appointmentDate}
                    onChange={handleChange}
                    min={new Date().toISOString().split('T')[0]}
                    required
                  />
                </div>

                <div>
                  <div className="flex items-center justify-between mb-2">
                    <label className="block text-sm font-medium text-gray-700">
                      <Clock className="w-4 h-4 inline mr-2" />
                      Available Time Slots ({slotMeta.slotDurationMinutes} min · {slotMeta.clinicTimezone})
                    </label>
                    {formData.doctorId && formData.appointmentDate && (
                      <button
                        type="button"
                        onClick={() => fetchAvailableSlots(formData.doctorId, formData.appointmentDate)}
                        className="text-xs text-green-700 hover:underline flex items-center gap-1"
                      >
                        <RefreshCw className="w-3 h-3" />
                        Refresh slots ({bookableCount} open)
                      </button>
                    )}
                  </div>

                  {!formData.doctorId || !formData.appointmentDate ? (
                    <p className="text-sm text-gray-500 p-3 bg-gray-50 rounded-lg border border-dashed border-gray-300">
                      Select a doctor and date to view open clinic slots.
                    </p>
                  ) : slotsLoading ? (
                    <p className="text-sm text-gray-500 p-3 bg-gray-50 rounded-lg">Loading available slots...</p>
                  ) : slots.length === 0 ? (
                    <p className="text-sm text-amber-700 p-3 bg-amber-50 rounded-lg border border-amber-200">
                      No clinic hours are scheduled for this doctor on the selected date.
                    </p>
                  ) : (
                    <div className="grid grid-cols-3 sm:grid-cols-4 md:grid-cols-6 gap-2">
                      {slots.map(slot => {
                        const selected = formData.appointmentTime === slot.startTime;
                        return (
                          <button
                            key={slot.startTime}
                            type="button"
                            disabled={!slot.bookable}
                            onClick={() => selectSlot(slot.startTime)}
                            className={`px-3 py-2 text-sm rounded-lg border font-medium transition ${
                              selected
                                ? 'bg-[#4CAF50] text-white border-[#4CAF50] shadow-sm'
                                : slot.bookable
                                  ? 'bg-white text-gray-800 border-gray-300 hover:border-[#4CAF50] hover:bg-green-50'
                                  : 'bg-gray-100 text-gray-400 border-gray-200 cursor-not-allowed line-through'
                            }`}
                            title={slot.bookable ? `${slot.startTime} - ${slot.endTime} (${slotMeta.clinicTimezone})` : slot.status}
                          >
                            {slot.startTime}
                          </button>
                        );
                      })}
                    </div>
                  )}
                </div>

                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-2">
                    Reason for Visit
                  </label>
                  <textarea
                    name="reason"
                    value={formData.reason}
                    onChange={handleChange}
                    rows="4"
                    placeholder="Describe your symptoms or reason for consultation..."
                    className="w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-[#4CAF50] focus:border-transparent"
                  />
                </div>

                <Button
                  type="submit"
                  disabled={loading || !formData.doctorId || !formData.appointmentDate || !formData.appointmentTime}
                  className="w-full bg-[#4CAF50] hover:bg-[#45a049] text-white py-3"
                >
                  {loading ? 'Reserving slot...' : 'Book Appointment'}
                </Button>
              </form>
            </CardContent>
          </Card>
        </motion.div>
      </div>
    </div>
  );
};

export default BookAppointment;
