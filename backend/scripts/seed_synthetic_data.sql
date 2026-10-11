-- Update existing patients with rich clinical profiles
UPDATE users SET 
  blood_type = 'O+', 
  allergies = 'Penicillin (Severe Rash)', 
  medications = 'Lisinopril 10mg daily, Omega-3 1g daily',
  emergency_contact = 'Sarah Smith (Wife)',
  emergency_phone = '0779988776',
  address = '42 Orchard Lane, Colombo 03',
  date_of_birth = '1989-05-15',
  gender = 'Male'
WHERE id = 1;

UPDATE users SET 
  blood_type = 'A+', 
  allergies = 'Sulfa drugs, Shellfish', 
  medications = 'Metformin 500mg BID, Atorvastatin 20mg',
  emergency_contact = 'Mark Johnson (Husband)',
  emergency_phone = '0778877665',
  address = '18 Park Avenue, Kandy',
  date_of_birth = '1984-08-22',
  gender = 'Female'
WHERE id = 2;

UPDATE users SET 
  blood_type = 'B+', 
  allergies = 'None known', 
  medications = 'Propranolol 10mg PRN',
  emergency_contact = 'Claire Brown (Mother)',
  emergency_phone = '0777766554',
  address = '95 Sea View Road, Galle',
  date_of_birth = '1992-11-30',
  gender = 'Male'
WHERE id = 3;

UPDATE users SET 
  blood_type = 'AB+', 
  allergies = 'Aspirin (Mild Gastric Distress)', 
  medications = 'Rosuvastatin 20mg, Thyroxine 50mcg',
  emergency_contact = 'Rohan Fernando (Brother)',
  emergency_phone = '0776655443',
  address = '12 Flower Road, Negombo',
  date_of_birth = '1987-03-10',
  gender = 'Female'
WHERE id = 4;

UPDATE users SET 
  blood_type = 'O-', 
  allergies = 'Latex, Codeine', 
  medications = 'Aspirin 81mg daily',
  emergency_contact = 'Linda Wilson (Sister)',
  emergency_phone = '0775544332',
  address = '77 Temple Road, Matara',
  date_of_birth = '1995-07-18',
  gender = 'Male'
WHERE id = 5;

-- Insert new synthetic patients
INSERT IGNORE INTO users (id, name, email, password, phone, date_of_birth, gender, blood_type, allergies, medications, emergency_contact, emergency_phone, address, role, created_at)
VALUES 
  (6, 'Sophia Martinez', 'sophia.m@example.com', 'password123', '0778901234', '1994-04-12', 'Female', 'A-', 'Codeine, Peanuts', 'Levothyroxine 75mcg daily', 'Carlos Martinez (Father)', '0774433221', '23 Victoria St, Colombo 07', 'PATIENT', NOW()),
  (7, 'Robert Taylor', 'robert.t@example.com', 'password123', '0779012345', '1978-09-25', 'Male', 'O-', 'Penicillin, NSAIDs', 'Amlodipine 10mg, Valsartan 160mg', 'Elena Taylor (Wife)', '0773322110', '88 Hillcrest Rd, Nuwara Eliya', 'PATIENT', NOW()),
  (8, 'Ananya Patel', 'ananya.p@example.com', 'password123', '0770123456', '2001-12-03', 'Female', 'B+', 'None known', 'None (Multivitamin only)', 'Pooja Patel (Mother)', '0772211009', '15 Lake Crescent, Kurunegala', 'PATIENT', NOW());

-- Insert additional doctors
INSERT IGNORE INTO doctors (id, name, specialization, email, phone, password, available, created_at)
VALUES 
  (2, 'Dr. Robert Chen', 'Neurology', 'robert.chen@mediway.com', '0771122334', 'doctor123', 1, NOW()),
  (3, 'Dr. Amanda White', 'Pediatrics', 'amanda.white@mediway.com', '0772233445', 'doctor123', 1, NOW()),
  (4, 'Dr. James Wilson', 'Orthopedics', 'james.wilson@mediway.com', '0773344556', 'doctor123', 1, NOW());

-- Add varied appointments for Dr. Sarah Johnson (doctor_id = 1)
INSERT INTO appointments (patient_id, doctor_id, appointment_date, status, notes, created_at)
VALUES 
  -- Today's visits
  (1, 1, '2026-10-11 09:30:00', 'COMPLETED', 'Morning follow-up for blood pressure control & lab review', NOW()),
  (2, 1, '2026-10-11 11:00:00', 'COMPLETED', 'Annual cardiac clearance and diabetic microvascular check', NOW()),
  (3, 1, '2026-10-11 14:15:00', 'SCHEDULED', '24-hour Holter monitor result review and palpitation follow-up', NOW()),
  (6, 1, '2026-10-11 16:30:00', 'SCHEDULED', 'Post-viral chest discomfort & exertional dyspnea assessment', NOW()),
  -- Upcoming visits
  (4, 1, '2026-10-12 10:30:00', 'SCHEDULED', 'Lipid panel recheck & carotid Doppler ultrasound follow-up', NOW()),
  (7, 1, '2026-10-13 14:00:00', 'SCHEDULED', 'Refractory hypertension evaluation & ambulatory BP review', NOW()),
  (8, 1, '2026-10-14 11:30:00', 'SCHEDULED', 'Pre-athletic sports medical exam and resting ECG screening', NOW());

-- Add rich clinical medical records under Dr. Sarah Johnson (doctor_id = 1)
INSERT INTO medical_records (patient_id, doctor_id, appointment_id, diagnosis, treatment, prescription, notes, record_date)
VALUES 
  (1, 1, 1, 
   'Stage 1 Essential Hypertension with Mild Sinus Bradycardia', 
   'Titrate ACE-inhibitor, implement DASH low-sodium diet (<2g/day), aerobic exercise 30 min 4x weekly.', 
   'Lisinopril 10mg PO once daily in the morning; Omega-3 Acid Ethyl Esters 1g PO daily with food.', 
   'Blood pressure in clinic 132/84 mmHg. Resting pulse 58 bpm. Serum creatinine 0.9 mg/dL. No peripheral edema noted. Schedule BMP recheck in 3 months.', 
   '2026-10-11 10:00:00'),

  (2, 1, 2, 
   'Type 2 Diabetes Mellitus with High Cardiovascular Risk', 
   'Cardioprotective glycemic management, weight maintenance, routine microalbuminuria screening.', 
   'Metformin 500mg PO BID with meals; Atorvastatin 20mg PO at bedtime; Empagliflozin 10mg PO once daily.', 
   'HbA1c steady at 6.8%. Resting 12-lead ECG reveals normal sinus rhythm without ischemic ST-T changes. Bilateral pedal pulses intact. Target LDL < 70 mg/dL.', 
   '2026-10-11 11:45:00'),

  (3, 1, 3, 
   'Paroxysmal Palpitations & Stress-Induced Sinus Tachycardia', 
   'Caffeine and stimulant restriction, 24-hr Holter monitor telemetry, stress-reduction breathing protocol.', 
   'Propranolol 10mg PO PRN for symptomatic episodes (max 30mg/day); Magnesium Glycinate 200mg nightly.', 
   'Echocardiogram was unremarkable, left ventricular ejection fraction 62%. Holter monitor showed isolated premature atrial complexes. Patient reassured.', 
   '2026-10-05 14:30:00'),

  (4, 1, 4, 
   'Mixed Hyperlipidemia with Mild Carotid Intima-Media Thickening', 
   'Aggressive lipid-lowering therapy, Mediterranean dietary protocol, repeat lipid profile in 8 weeks.', 
   'Rosuvastatin 20mg PO once daily at bedtime; CoQ10 100mg PO daily supplement.', 
   'Baseline fasting total cholesterol 248 mg/dL, LDL-C 164 mg/dL, Triglycerides 190 mg/dL. Liver transaminases ALT/AST within normal limits. Monitored for myopathy.', 
   '2026-09-28 15:15:00'),

  (5, 1, 7, 
   'Mild Aortic Valve Sclerosis with Exertional Fatigue', 
   'Annual transthoracic echocardiographic surveillance, symptom tracking for dyspnea on exertion.', 
   'Aspirin 81mg PO daily; Daily Multivitamin with iron.', 
   'Echo demonstrated peak aortic jet velocity of 2.1 m/s, no hemodynamically significant transvalvular gradient. Advised to report any lightheadedness or presyncope.', 
   '2026-09-20 09:30:00'),

  (7, 1, NULL, 
   'Refractory Essential Hypertension on Dual Antihypertensive Therapy', 
   'Step-up triple antihypertensive regimen, home automated BP logging twice daily, reduce sodium intake.', 
   'Amlodipine 10mg PO once daily; Valsartan 160mg PO once daily; Hydrochlorothiazide 12.5mg PO once daily.', 
   'Clinic BP elevated at 154/96 mmHg. Renal Doppler ultrasound showed no renal artery stenosis. BMP showed normal potassium (4.2 mEq/L) and eGFR 88 mL/min.', 
   '2026-08-15 16:00:00');
