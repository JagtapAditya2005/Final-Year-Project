import React, { useState, useEffect, useRef } from 'react';
import { api } from '../services/api';
import { StatusBadge } from '../components/StatusBadge';
import { TableSkeleton } from '../components/Skeleton';
import { EmptyState } from '../components/EmptyState';
import { ConfirmationDialog } from '../components/ConfirmationDialog';
import { Pagination } from '../components/Pagination';
import { useToast } from '../context/ToastContext';
import { 
  Users, 
  UserPlus, 
  Search, 
  Fingerprint, 
  X,
  UserX,
  UserCheck,
  Mail,
  Phone,
  Briefcase,
  Building,
  Camera,
  Trash2,
  Sparkles,
  RefreshCw,
  CheckCircle2,
  AlertCircle,
  Loader2,
  Video,
  Maximize2,
  Play,
  Square,
  RotateCcw,
  Check,
  Zap
} from 'lucide-react';

export const StaffManagementPage = () => {
  const toast = useToast();
  const [staffList, setStaffList] = useState([]);
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(1);
  const pageSize = 10;

  // Modals state
  const [showAddModal, setShowAddModal] = useState(false);
  const [showBioModal, setShowBioModal] = useState(false);
  const [selectedStaff, setSelectedStaff] = useState(null);
  const [bioStatus, setBioStatus] = useState('ENROLLED');
  const [bioSamples, setBioSamples] = useState(100);

  // Biometric Face Capture & Model Training States (Direct Camera Capture)
  const [addFaceImages, setAddFaceImages] = useState([]);
  const [isAddCameraActive, setIsAddCameraActive] = useState(false);
  const [addBurstCount, setAddBurstCount] = useState(0);

  const [bioFaceImages, setBioFaceImages] = useState([]);
  const [isBioCameraActive, setIsBioCameraActive] = useState(false);
  const [bioBurstCount, setBioBurstCount] = useState(0);
  const [bioRetraining, setBioRetraining] = useState(false);
  const [addConsentGiven, setAddConsentGiven] = useState(true);
  const [bioConsentGiven, setBioConsentGiven] = useState(true);
  const [bioDeleting, setBioDeleting] = useState(false);
  const [departmentsList, setDepartmentsList] = useState(['Computer Engineering', 'Information Technology', 'Electronics Engineering', 'Administration']);
  const [designationsList, setDesignationsList] = useState(['Assistant Professor', 'Associate Professor', 'Professor', 'Lab Assistant', 'System Administrator']);

  // Edit Staff Modal
  const [showEditModal, setShowEditModal] = useState(false);
  const [editingStaff, setEditingStaff] = useState(null);
  const [editForm, setEditForm] = useState({
    firstName: '',
    lastName: '',
    email: '',
    mobileNumber: '',
    department: '',
    designation: '',
  });

  const addVideoRef = useRef(null);
  const addStreamRef = useRef(null);
  const bioVideoRef = useRef(null);
  const bioStreamRef = useRef(null);

  // Big Screen Camera Studio States (Python model camera style: 100 images)
  const [isBigCameraOpen, setIsBigCameraOpen] = useState(false);
  const [bigCameraTarget, setBigCameraTarget] = useState('add'); // 'add' | 'bio'
  const [bigCameraActive, setBigCameraActive] = useState(false);
  const [autoScanning, setAutoScanning] = useState(false);
  const [scanCount, setScanCount] = useState(0);
  const [capturedBatch, setCapturedBatch] = useState([]);
  const [shutterFlash, setShutterFlash] = useState(false);

  const bigVideoRef = useRef(null);
  const bigStreamRef = useRef(null);
  const autoScanIntervalRef = useRef(null);

  // Deactivate confirmation state
  const [confirmDialog, setConfirmDialog] = useState({
    isOpen: false,
    staffId: null,
    staffName: '',
    currentActive: true,
  });

  // Add Staff Form
  const [formData, setFormData] = useState({
    username: '',
    password: '',
    staffCode: '',
    firstName: '',
    lastName: '',
    email: '',
    mobileNumber: '',
    phone: '',
    department: 'Computer Engineering',
    designation: 'Assistant Professor',
    role: 'ROLE_STAFF',
  });
  const [submitting, setSubmitting] = useState(false);
  const [trainingMessage, setTrainingMessage] = useState('');

  useEffect(() => {
    fetchStaff();
  }, [search]);

  useEffect(() => {
    api.departments.getAll(true)
      .then((res) => {
        if (res?.success && Array.isArray(res.data) && res.data.length > 0) {
          setDepartmentsList(res.data.map((d) => d.name));
        }
      })
      .catch(() => {});
    api.designations.getAll(true)
      .then((res) => {
        if (res?.success && Array.isArray(res.data) && res.data.length > 0) {
          setDesignationsList(res.data.map((d) => d.name));
        }
      })
      .catch(() => {});
  }, []);

  const fetchStaff = async () => {
    setLoading(true);
    try {
      const res = await api.staff.getAll({ search: search.trim(), page: 0, size: 100 });
      if (res.success && res.data) {
        setStaffList(res.data.content || []);
      }
    } catch (err) {
      toast.error('Data Fetch Error', err.message || 'Failed to load staff list');
    } finally {
      setLoading(false);
    }
  };

  const handleToggleStatusClick = (st) => {
    if (st.active) {
      // Require confirmation for deactivation
      setConfirmDialog({
        isOpen: true,
        staffId: st.id,
        staffName: st.fullName,
        currentActive: true,
      });
    } else {
      // Direct activation
      executeStatusToggle(st.id, false);
    }
  };

  const executeStatusToggle = async (staffId, currentActive) => {
    try {
      const res = await api.staff.updateStatus(staffId, !currentActive);
      if (res.success) {
        toast.success(
          'Status Updated',
          `Staff account ${!currentActive ? 'activated' : 'deactivated'} successfully.`
        );
        fetchStaff();
      }
    } catch (err) {
      toast.error('Update Failed', err.message || 'Failed to update staff status');
    } finally {
      setConfirmDialog({ isOpen: false, staffId: null, staffName: '', currentActive: true });
    }
  };

  const startCamera = async (videoRef, streamRef, setIsActive) => {
    try {
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        throw new Error('Camera access not supported by your browser environment');
      }
      const mediaStream = await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: 'user' },
        audio: false,
      });
      streamRef.current = mediaStream;
      if (videoRef.current) {
        videoRef.current.srcObject = mediaStream;
        videoRef.current.play().catch((err) => console.warn('Play error:', err));
      }
      setIsActive(true);
    } catch (err) {
      toast.error('Camera Error', err.message || 'Could not access webcam.');
      setIsActive(false);
    }
  };

  const stopCamera = (videoRef, streamRef, setIsActive) => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    setIsActive(false);
  };

  const capturePhotoFromVideo = (videoRef, setImages) => {
    if (!videoRef.current) return;
    const video = videoRef.current;
    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth || 640;
    canvas.height = video.videoHeight || 480;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const base64Data = canvas.toDataURL('image/jpeg', 0.88);
    setImages((prev) => [...prev, base64Data]);
  };

  const handleBurstScan = async (videoRef, setImages, setBurstState) => {
    if (!videoRef.current) return;
    for (let i = 1; i <= 5; i++) {
      setBurstState(i);
      capturePhotoFromVideo(videoRef, setImages);
      await new Promise((res) => setTimeout(res, 350));
    }
    setBurstState(0);
    toast.success('Burst Scan Complete', 'Captured 5 face variations for training.');
  };

  // Auto-suggest next available Staff Code (e.g. EMP007)
  const calculateNextStaffCode = (list) => {
    let maxNum = 0;
    (list || []).forEach((st) => {
      const code = st.staffCode || '';
      const match = code.match(/^(?:EMP|STF|STAFF)?0*(\d+)$/i);
      if (match) {
        const num = parseInt(match[1], 10);
        if (!isNaN(num) && num > maxNum) {
          maxNum = num;
        }
      }
    });
    const nextNum = maxNum + 1;
    return `EMP${String(nextNum).padStart(3, '0')}`;
  };

  const fetchSuggestedStaffCode = async () => {
    const fallback = calculateNextStaffCode(staffList);
    try {
      const res = await api.staff.getNextCode();
      if (res.success && res.data?.suggestedCode) {
        return res.data.suggestedCode;
      }
    } catch (e) {
      // fallback already available
    }
    return fallback;
  };

  const handleOpenAddModal = async () => {
    setAddFaceImages([]);
    setIsAddCameraActive(false);

    // Initial instant suggestion from loaded staff list
    const immediateCode = calculateNextStaffCode(staffList);
    setFormData({
      username: '',
      password: '',
      staffCode: immediateCode,
      firstName: '',
      lastName: '',
      email: '',
      mobileNumber: '',
      phone: '',
      department: departmentsList[0] || 'Computer Engineering',
      designation: designationsList[0] || 'Assistant Professor',
      role: 'ROLE_STAFF',
    });
    setAddConsentGiven(true);
    setShowAddModal(true);

    // Synchronize with server suggestion
    try {
      const serverCode = await fetchSuggestedStaffCode();
      if (serverCode) {
        setFormData((prev) => ({ ...prev, staffCode: serverCode }));
      }
    } catch (err) {
      // Keep immediateCode
    }
  };

  const removeImageAt = (index, setImages) => {
    setImages((prev) => prev.filter((_, i) => i !== index));
  };

  const getStageInfo = (count) => {
    if (count < 25) {
      return {
        stageNum: '1 / 4',
        title: 'LOOK STRAIGHT',
        subtitle: 'Look directly into the camera with a neutral, steady expression',
        color: 'from-emerald-500/20 to-teal-500/20 text-emerald-400 border-emerald-500/40',
        ringColor: 'border-emerald-400',
        laserColor: 'bg-emerald-400',
        badge: 'bg-emerald-500/20 text-emerald-300 border-emerald-500/40',
      };
    } else if (count < 50) {
      return {
        stageNum: '2 / 4',
        title: 'TURN SLIGHTLY LEFT',
        subtitle: 'Slowly tilt or turn your head slightly to your left',
        color: 'from-blue-500/20 to-cyan-500/20 text-cyan-400 border-cyan-500/40',
        ringColor: 'border-cyan-400',
        laserColor: 'bg-cyan-400',
        badge: 'bg-cyan-500/20 text-cyan-300 border-cyan-500/40',
      };
    } else if (count < 75) {
      return {
        stageNum: '3 / 4',
        title: 'TURN SLIGHTLY RIGHT',
        subtitle: 'Slowly tilt or turn your head slightly to your right',
        color: 'from-purple-500/20 to-indigo-500/20 text-purple-400 border-purple-500/40',
        ringColor: 'border-purple-400',
        laserColor: 'bg-purple-400',
        badge: 'bg-purple-500/20 text-purple-300 border-purple-500/40',
      };
    } else if (count < 100) {
      return {
        stageNum: '4 / 4',
        title: 'TILT & DISTANCE',
        subtitle: 'Move slightly closer or tilt your head up/down slightly',
        color: 'from-amber-500/20 to-orange-500/20 text-amber-400 border-amber-500/40',
        ringColor: 'border-amber-400',
        laserColor: 'bg-amber-400',
        badge: 'bg-amber-500/20 text-amber-300 border-amber-500/40',
      };
    } else {
      return {
        stageNum: 'COMPLETE',
        title: 'SCAN COMPLETE (100/100)',
        subtitle: 'All 100 face images captured! Ready to train FaceNet AI model.',
        color: 'from-emerald-500/30 to-green-500/30 text-emerald-300 border-emerald-400/50',
        ringColor: 'border-emerald-400',
        laserColor: 'bg-emerald-400',
        badge: 'bg-emerald-500/30 text-emerald-200 border-emerald-400',
      };
    }
  };

  const triggerBigCameraCapture = () => {
    if (!bigVideoRef.current) return null;
    const video = bigVideoRef.current;
    if (video.videoWidth === 0 || video.videoHeight === 0) return null;

    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth || 640;
    canvas.height = video.videoHeight || 480;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const base64Data = canvas.toDataURL('image/jpeg', 0.85);

    setShutterFlash(true);
    setTimeout(() => setShutterFlash(false), 60);

    return base64Data;
  };

  const start100AutoScan = () => {
    if (autoScanning || scanCount >= 100) return;
    setAutoScanning(true);

    autoScanIntervalRef.current = setInterval(() => {
      setCapturedBatch((prev) => {
        if (prev.length >= 100) {
          clearInterval(autoScanIntervalRef.current);
          setAutoScanning(false);
          return prev;
        }
        const img = triggerBigCameraCapture();
        if (img) {
          const next = [...prev, img];
          setScanCount(next.length);
          if (next.length >= 100) {
            clearInterval(autoScanIntervalRef.current);
            setAutoScanning(false);
          }
          return next;
        }
        return prev;
      });
    }, 90);
  };

  const stopAutoScan = () => {
    if (autoScanIntervalRef.current) {
      clearInterval(autoScanIntervalRef.current);
      autoScanIntervalRef.current = null;
    }
    setAutoScanning(false);
  };

  const resetCapturedBatch = () => {
    stopAutoScan();
    setCapturedBatch([]);
    setScanCount(0);
  };

  const handleApplyCapturedPhotos = () => {
    stopAutoScan();
    if (bigCameraTarget === 'add') {
      setAddFaceImages(capturedBatch);
      toast.success('Photos Attached', `Attached ${capturedBatch.length} face images for registration & model training.`);
    } else {
      setBioFaceImages(capturedBatch);
      toast.success('Photos Attached', `Attached ${capturedBatch.length} face images for biometric model retraining.`);
    }
    closeBigCamera();
  };

  const openBigCamera = (target = 'add') => {
    setBigCameraTarget(target);
    const initialList = target === 'add' ? addFaceImages : bioFaceImages;
    setCapturedBatch(initialList);
    setScanCount(initialList.length);
    setIsBigCameraOpen(true);
  };

  const closeBigCamera = () => {
    stopAutoScan();
    stopCamera(bigVideoRef, bigStreamRef, setBigCameraActive);
    setIsBigCameraOpen(false);
  };

  useEffect(() => {
    if (isBigCameraOpen) {
      startCamera(bigVideoRef, bigStreamRef, setBigCameraActive);
    } else {
      stopAutoScan();
      stopCamera(bigVideoRef, bigStreamRef, setBigCameraActive);
    }
    return () => {
      stopAutoScan();
      stopCamera(bigVideoRef, bigStreamRef, setBigCameraActive);
    };
  }, [isBigCameraOpen]);

  const handleAddStaff = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    if (addFaceImages.length > 0) {
      setTrainingMessage('Registering staff & training FaceNet AI model...');
    }
    try {
      const payload = {
        ...formData,
        mobileNumber: formData.mobileNumber.trim(),
        phone: (formData.phone || formData.mobileNumber).trim(),
        faceImages: addFaceImages,
        consentGiven: addConsentGiven,
        consentVersion: 'v1.0',
      };
      const res = await api.staff.create(payload);
      if (res.success) {
        if (addFaceImages.length > 0) {
          toast.success(
            'Staff Enrolled & Model Ready!',
            `${formData.firstName} ${formData.lastName} (${formData.staffCode}) registered. FaceNet model has been trained and is ready to predict.`
          );
        } else {
          toast.success(
            'Staff Member Created',
            `${formData.firstName} ${formData.lastName} (${formData.staffCode}) registered.`
          );
        }
        stopCamera(addVideoRef, addStreamRef, setIsAddCameraActive);
        setShowAddModal(false);
        setAddFaceImages([]);
        fetchStaff();
        setFormData({
          username: '',
          password: '',
        staffCode: '',
        firstName: '',
        lastName: '',
        email: '',
        mobileNumber: '',
        phone: '',
        department: departmentsList[0] || 'Computer Engineering',
        designation: designationsList[0] || 'Assistant Professor',
        role: 'ROLE_STAFF',
      });
      }
    } catch (err) {
      toast.error('Registration Error', err.message || 'Failed to create staff member');
    } finally {
      setSubmitting(false);
      setTrainingMessage('');
    }
  };

  const openBiometricModal = (staff) => {
    setSelectedStaff(staff);
    setBioStatus(staff.biometricStatus || 'ENROLLED');
    setBioSamples(staff.totalSamples ?? 0);
    setBioFaceImages([]);
    setIsBioCameraActive(false);
    setShowBioModal(true);
  };

  const handleEnrollBioFaces = async () => {
    if (!selectedStaff || bioFaceImages.length === 0) return;
    if (!bioConsentGiven) {
      toast.warning('Consent Required', 'Please confirm staff biometric consent before enrollment.');
      return;
    }
    setBioRetraining(true);
    try {
      const res = await api.staff.enrollBiometric(selectedStaff.id, {
        faceImages: bioFaceImages,
        consentGiven: bioConsentGiven,
        consentVersion: 'v1.0',
      });
      if (res.success) {
        const updatedTotal = res.data?.totalSamples ?? bioFaceImages.length;
        toast.success(
          'FaceNet Model Retrained!',
          `Stored ${bioFaceImages.length} new photos & embeddings for ${selectedStaff.fullName} (Total frames: ${updatedTotal}).`
        );
        stopCamera(bioVideoRef, bioStreamRef, setIsBioCameraActive);
        setShowBioModal(false);
        fetchStaff();
      }
    } catch (err) {
      toast.error('Retraining Error', err.message || 'Failed to retrain model with face photos');
    } finally {
      setBioRetraining(false);
    }
  };

  const handleDeleteBiometric = async () => {
    if (!selectedStaff) return;
    setBioDeleting(true);
    try {
      const res = await api.staff.deleteBiometric(selectedStaff.id);
      if (res.success) {
        toast.success('Biometrics Deleted', `Face templates removed for ${selectedStaff.fullName}.`);
        setShowBioModal(false);
        fetchStaff();
      }
    } catch (err) {
      toast.error('Delete Failed', err.message || 'Could not delete biometric templates');
    } finally {
      setBioDeleting(false);
    }
  };

  const handleOpenEditModal = (st) => {
    setEditingStaff(st);
    setEditForm({
      firstName: st.firstName || '',
      lastName: st.lastName || '',
      email: st.email || '',
      mobileNumber: st.mobileNumber || st.phone || '',
      department: st.department || '',
      designation: st.designation || '',
    });
    setShowEditModal(true);
  };

  const handleEditStaff = async (e) => {
    e.preventDefault();
    if (!editingStaff) return;
    setSubmitting(true);
    try {
      const res = await api.staff.update(editingStaff.id, editForm);
      if (res.success) {
        toast.success('Profile Updated', `Updated ${editForm.firstName} ${editForm.lastName}.`);
        setShowEditModal(false);
        fetchStaff();
      }
    } catch (err) {
      toast.error('Update Failed', err.message || 'Failed to update staff profile');
    } finally {
      setSubmitting(false);
    }
  };

  const handleUpdateBiometric = async (e) => {
    e.preventDefault();
    if (!selectedStaff) return;
    try {
      const res = await api.staff.updateBiometric(selectedStaff.id, {
        status: bioStatus,
        totalSamples: Number(bioSamples),
        modelVersion: 'facenet-vggface2-v2',
        notes: 'Updated via Staff Management console',
      });
      if (res.success) {
        toast.success(
          'Biometrics Updated',
          `Model enrollment for ${selectedStaff.fullName} saved.`
        );
        setShowBioModal(false);
        fetchStaff();
      }
    } catch (err) {
      toast.error('Biometric Update Error', err.message || 'Failed to update biometric status');
    }
  };

  // Client-side pagination slice
  const paginatedStaff = staffList.slice((page - 1) * pageSize, page * pageSize);

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 pb-4 border-b border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight text-slate-900 dark:text-slate-100">
            Staff Directory & Biometrics
          </h1>
          <p className="text-sm text-slate-400 mt-1">
            Manage staff profiles, privileges, and FaceNet biometric embeddings.
          </p>
        </div>

        <button
          type="button"
          onClick={handleOpenAddModal}
          className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-4 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-sm font-medium transition-colors shadow-xs"
        >
          <UserPlus size={16} />
          <span>Add Staff Member</span>
        </button>
      </div>

      {/* Search Input Bar */}
      <div className="bg-slate-900 border border-slate-800 rounded-lg p-3">
        <div className="relative">
          <div className="pointer-events-none absolute inset-y-0 left-0 flex items-center pl-3 text-slate-400">
            <Search size={16} />
          </div>
          <input
            type="text"
            className="block w-full rounded-md border border-slate-800 bg-slate-950 pl-9 pr-8 py-2 text-sm text-slate-100 placeholder-slate-500 focus:border-blue-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500 transition-colors"
            placeholder="Search by name, employee code (EMP001), email, or department..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(1);
            }}
          />
          {search && (
            <button
              type="button"
              onClick={() => {
                setSearch('');
                setPage(1);
              }}
              className="absolute inset-y-0 right-0 flex items-center pr-2.5 text-slate-400 hover:text-slate-200"
              aria-label="Clear search"
            >
              <X size={15} />
            </button>
          )}
        </div>
      </div>

      {/* Main Content Area */}
      {loading ? (
        <TableSkeleton rows={5} cols={6} />
      ) : staffList.length === 0 ? (
        <EmptyState
          icon={Users}
          title={search ? 'No staff found matching search' : 'No staff profiles recorded'}
          description={
            search
              ? `No registered staff match "${search}". Try searching by another keyword.`
              : 'Get started by creating your first staff member profile with biometric data.'
          }
          actionLabel={search ? 'Clear Search Filter' : 'Register First Staff Member'}
          onAction={search ? () => setSearch('') : handleOpenAddModal}
        />
      ) : (
        <div className="space-y-4">
          {/* DESKTOP TABLE VIEW (hidden on mobile, visible on md+) */}
          <div className="hidden md:block bg-slate-900 border border-slate-800 rounded-lg overflow-hidden shadow-xs">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-white dark:bg-slate-950 text-[11px] font-semibold text-slate-600 dark:text-slate-400 uppercase tracking-wider border-b border-slate-200 dark:border-slate-800">
                  <tr className="bg-white dark:bg-slate-950">
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Code</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Staff Member</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Department & Role</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Contact</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Biometrics</th>
                    <th className="py-3.5 px-4 bg-white dark:bg-slate-950">Status</th>
                    <th className="py-3.5 px-4 text-right bg-white dark:bg-slate-950">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800 text-slate-300">
                  {paginatedStaff.map((st) => (
                    <tr key={st.id} className="hover:bg-slate-800/40 transition-colors">
                      <td className="py-3 px-4 font-mono text-xs font-semibold text-blue-400">
                        {st.staffCode}
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-medium text-slate-100">{st.fullName}</div>
                        <div className="text-xs text-slate-500">@{st.username}</div>
                      </td>
                      <td className="py-3 px-4">
                        <div className="text-slate-200">{st.department}</div>
                        <div className="text-xs text-slate-500 mt-0.5">{st.designation}</div>
                      </td>
                      <td className="py-3 px-4 text-xs">
                        <div className="text-slate-300">{st.email}</div>
                        {(st.mobileNumber || st.phone) && <div className="text-slate-500 mt-0.5">{st.mobileNumber || st.phone}</div>}
                      </td>
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-1.5">
                          <StatusBadge status={st.biometricStatus} size="sm" />
                          {st.totalSamples > 0 && (
                            <span className="text-[11px] text-slate-500 font-mono">
                              ({st.totalSamples}f)
                            </span>
                          )}
                        </div>
                      </td>
                      <td className="py-3 px-4">
                        <span className={`inline-flex items-center gap-1.5 text-xs font-medium px-2 py-0.5 rounded-full ${
                          st.active 
                            ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20' 
                            : 'bg-red-500/10 text-red-400 border border-red-500/20'
                        }`}>
                          <span className={`w-1.5 h-1.5 rounded-full ${st.active ? 'bg-emerald-500' : 'bg-red-500'}`} />
                          {st.active ? 'Active' : 'Inactive'}
                        </span>
                      </td>
                      <td className="py-3 px-4 text-right">
                        <div className="flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => handleOpenEditModal(st)}
                            className="px-2 py-1 text-xs font-medium text-slate-300 hover:text-slate-100 bg-slate-800 hover:bg-slate-700 rounded-md transition-colors cursor-pointer"
                            title="Edit Staff Profile"
                          >
                            Edit
                          </button>
                          <button
                            type="button"
                            onClick={() => openBiometricModal(st)}
                            className="p-1.5 text-slate-400 hover:text-blue-400 hover:bg-slate-800 rounded-md transition-colors cursor-pointer"
                            title="Manage FaceNet Biometrics"
                          >
                            <Fingerprint size={16} />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleToggleStatusClick(st)}
                            className={`px-2.5 py-1 rounded-md text-xs font-medium border transition-colors ${
                              st.active
                                ? 'bg-red-500/10 hover:bg-red-500/20 text-red-400 border-red-500/20'
                                : 'bg-emerald-500/10 hover:bg-emerald-500/20 text-emerald-400 border-emerald-500/20'
                            }`}
                          >
                            {st.active ? 'Deactivate' : 'Activate'}
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* MOBILE CARDS VIEW (visible on mobile, hidden on md+) */}
          <div className="md:hidden space-y-3">
            {paginatedStaff.map((st) => (
              <div 
                key={st.id} 
                className="bg-slate-900 border border-slate-800 rounded-lg p-4 space-y-3 shadow-xs"
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <span className="font-mono text-xs font-semibold text-blue-400">
                      {st.staffCode}
                    </span>
                    <h3 className="text-sm font-semibold text-slate-100 mt-0.5">{st.fullName}</h3>
                    <p className="text-xs text-slate-500">@{st.username}</p>
                  </div>
                  <span className={`inline-flex items-center gap-1 text-xs font-medium px-2 py-0.5 rounded-full ${
                    st.active 
                      ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20' 
                      : 'bg-red-500/10 text-red-400 border border-red-500/20'
                  }`}>
                    <span className={`w-1.5 h-1.5 rounded-full ${st.active ? 'bg-emerald-500' : 'bg-red-500'}`} />
                    {st.active ? 'Active' : 'Inactive'}
                  </span>
                </div>

                <div className="pt-2 border-t border-slate-800/80 space-y-1 text-xs text-slate-400">
                  <div className="flex items-center gap-2">
                    <Building size={13} className="text-slate-500 shrink-0" />
                    <span>{st.department} • {st.designation}</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <Mail size={13} className="text-slate-500 shrink-0" />
                    <span className="truncate">{st.email}</span>
                  </div>
                  {(st.mobileNumber || st.phone) && (
                    <div className="flex items-center gap-2">
                      <Phone size={13} className="text-slate-500 shrink-0" />
                      <span className="truncate">{st.mobileNumber || st.phone}</span>
                    </div>
                  )}
                </div>

                <div className="pt-2 border-t border-slate-800/80 flex items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5">
                    <StatusBadge status={st.biometricStatus} size="sm" />
                    {st.totalSamples > 0 && (
                      <span className="text-[11px] text-slate-500 font-mono">
                        ({st.totalSamples} imgs)
                      </span>
                    )}
                  </div>

                  <div className="flex items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() => handleOpenEditModal(st)}
                      className="px-2.5 py-1.5 text-xs font-medium text-slate-300 bg-slate-800 rounded-md"
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      onClick={() => openBiometricModal(st)}
                      className="p-1.5 text-slate-400 hover:text-blue-400 bg-slate-800 rounded-md"
                      title="Manage Biometrics"
                    >
                      <Fingerprint size={16} />
                    </button>
                    <button
                      type="button"
                      onClick={() => handleToggleStatusClick(st)}
                      className={`px-3 py-1.5 rounded-md text-xs font-medium border ${
                        st.active
                          ? 'bg-red-500/10 text-red-400 border-red-500/20'
                          : 'bg-emerald-500/10 text-emerald-400 border-emerald-500/20'
                      }`}
                    >
                      {st.active ? 'Deactivate' : 'Activate'}
                    </button>
                  </div>
                </div>
              </div>
            ))}
          </div>

          {/* Pagination */}
          <Pagination
            currentPage={page - 1}
            totalPages={Math.max(1, Math.ceil(staffList.length / pageSize))}
            totalElements={staffList.length}
            pageSize={pageSize}
            onPageChange={(zeroIdx) => setPage(zeroIdx + 1)}
          />
        </div>
      )}

      {/* Confirmation Dialog for Deactivation */}
      <ConfirmationDialog
        isOpen={confirmDialog.isOpen}
        title="Deactivate Staff Account"
        message={`Are you sure you want to deactivate ${confirmDialog.staffName}? This will prevent them from signing in and recording attendance until reactivated.`}
        confirmLabel="Deactivate Account"
        cancelLabel="Cancel"
        isDanger={true}
        onConfirm={() => executeStatusToggle(confirmDialog.staffId, confirmDialog.currentActive)}
        onCancel={() => setConfirmDialog({ isOpen: false, staffId: null, staffName: '', currentActive: true })}
      />

      {/* Add Staff Modal */}
      {showAddModal && (
        <div 
          className="fixed inset-0 z-50 overflow-y-auto bg-slate-950/80 backdrop-blur-xs flex items-center justify-center p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="relative w-full max-w-2xl bg-slate-900 border border-slate-800 rounded-xl p-6 shadow-2xl space-y-4 max-h-[90vh] overflow-y-auto">
            <div className="flex items-center justify-between pb-3 border-b border-slate-800">
              <div className="flex items-center gap-2">
                <UserPlus size={18} className="text-blue-500" />
                <h3 className="text-base font-semibold text-slate-100">Register New Staff Member</h3>
              </div>
              <button
                type="button"
                onClick={() => {
                  stopCamera(addVideoRef, addStreamRef, setIsAddCameraActive);
                  setShowAddModal(false);
                }}
                className="text-slate-400 hover:text-slate-200 p-1 rounded-md"
              >
                <X size={18} />
              </button>
            </div>

            <form onSubmit={handleAddStaff} className="space-y-4 text-xs">
              {/* Profile Details */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">First Name</label>
                  <input
                    type="text"
                    required
                    value={formData.firstName}
                    onChange={(e) => setFormData({ ...formData, firstName: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Last Name</label>
                  <input
                    type="text"
                    required
                    value={formData.lastName}
                    onChange={(e) => setFormData({ ...formData, lastName: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <div className="flex items-center justify-between mb-1">
                    <label className="block text-slate-300 font-medium">Staff Code / ID</label>
                    <button
                      type="button"
                      onClick={async () => {
                        const code = await fetchSuggestedStaffCode();
                        setFormData((prev) => ({ ...prev, staffCode: code }));
                        toast.info('ID Suggested', `Assigned next available ID: ${code}`);
                      }}
                      className="text-[10px] text-blue-400 hover:text-blue-300 flex items-center gap-1 cursor-pointer font-medium"
                      title="Generate next available ID"
                    >
                      <RefreshCw size={10} />
                      <span>Suggest Next ID</span>
                    </button>
                  </div>
                  <div className="relative">
                    <input
                      type="text"
                      required
                      placeholder="EMP007"
                      value={formData.staffCode}
                      onChange={(e) => setFormData({ ...formData, staffCode: e.target.value.toUpperCase() })}
                      className="w-full font-mono bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500 pr-24"
                    />
                    <div className="absolute inset-y-0 right-0 flex items-center pr-2 pointer-events-none">
                      <span className="text-[10px] bg-blue-500/20 text-blue-400 border border-blue-500/30 px-1.5 py-0.5 rounded font-mono">
                        Auto-Suggested
                      </span>
                    </div>
                  </div>
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">System Role</label>
                  <select
                    value={formData.role}
                    onChange={(e) => setFormData({ ...formData, role: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  >
                    <option value="ROLE_STAFF">Staff</option>
                    <option value="ROLE_TEACHER">Teacher</option>
                    <option value="ROLE_ADMIN">Admin</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Username</label>
                  <input
                    type="text"
                    required
                    value={formData.username}
                    onChange={(e) => setFormData({ ...formData, username: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Password</label>
                  <input
                    type="password"
                    required
                    value={formData.password}
                    onChange={(e) => setFormData({ ...formData, password: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Email Address</label>
                  <input
                    type="email"
                    required
                    value={formData.email}
                    onChange={(e) => setFormData({ ...formData, email: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Mobile Number</label>
                  <input
                    type="tel"
                    required
                    maxLength={20}
                    placeholder="+91 9876543210"
                    value={formData.mobileNumber}
                    onChange={(e) => setFormData({ ...formData, mobileNumber: e.target.value, phone: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 placeholder-slate-500 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Department</label>
                  <select
                    value={formData.department}
                    onChange={(e) => setFormData({ ...formData, department: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  >
                    {departmentsList.map((dept) => (
                      <option key={dept} value={dept}>{dept}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Designation</label>
                  <select
                    value={formData.designation}
                    onChange={(e) => setFormData({ ...formData, designation: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500"
                  >
                    {designationsList.map((desig) => (
                      <option key={desig} value={desig}>{desig}</option>
                    ))}
                  </select>
                </div>
              </div>

              <label className="flex items-start gap-2 text-[11px] text-slate-300 pt-1 cursor-pointer">
                <input
                  type="checkbox"
                  checked={addConsentGiven}
                  onChange={(e) => setAddConsentGiven(e.target.checked)}
                  className="mt-0.5 accent-blue-600"
                />
                <span>Biometric consent recorded for facial embedding enrollment (Policy v1.0).</span>
              </label>

              {/* BIOMETRIC FACE ENROLLMENT & MODEL RETRAINING SECTION */}
              <div className="pt-3 border-t border-slate-800 space-y-3">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <Sparkles size={16} className="text-amber-400" />
                    <span className="font-semibold text-slate-200">Face Biometrics & Automatic Model Training</span>
                  </div>
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-blue-500/10 text-blue-400 border border-blue-500/20">
                    Auto-Trains Model
                  </span>
                </div>

                <p className="text-[11px] text-slate-400">
                  Capture face photos via live camera so the FaceNet model will train immediately upon creation and be ready to predict attendance for this member.
                </p>

                {/* BIG SCREEN CAMERA STUDIO LAUNCH CARD */}
                <div className="bg-gradient-to-r from-blue-950/70 via-indigo-950/40 to-slate-900 border border-blue-500/30 rounded-xl p-3.5 flex flex-col sm:flex-row items-center justify-between gap-3 shadow-md">
                  <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-lg bg-blue-600/20 border border-blue-500/40 flex items-center justify-center text-blue-400 shrink-0 shadow-inner">
                      <Maximize2 size={20} />
                    </div>
                    <div>
                      <h4 className="text-xs font-semibold text-slate-100 flex items-center gap-2">
                        <span>Big Screen Camera (100 Photos)</span>
                        <span className="px-1.5 py-0.5 rounded-full text-[9px] font-bold bg-emerald-500/20 text-emerald-400 border border-emerald-500/30">
                          Recommended
                        </span>
                      </h4>
                      <p className="text-[10px] text-slate-400 mt-0.5">
                        Opens full-screen camera studio with live pose guidance to capture 100 images like the Python model camera.
                      </p>
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => openBigCamera('add')}
                    className="w-full sm:w-auto inline-flex items-center justify-center gap-1.5 px-3.5 py-2 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white font-medium text-xs rounded-lg shadow-md transition-all shrink-0 cursor-pointer"
                  >
                    <Camera size={14} />
                    <span>Open Camera (100 Photos)</span>
                  </button>
                </div>

                {/* Live Webcam Viewfinder Section (Camera Capture Only) */}
                <div className="space-y-2.5">
                  <div className="flex items-center justify-between text-xs pb-1">
                    <span className="text-slate-300 font-medium flex items-center gap-1.5">
                      <Camera size={14} className="text-blue-400" />
                      <span>Live Webcam Capture</span>
                    </span>
                    {isAddCameraActive && (
                      <span className="text-[11px] text-emerald-400 flex items-center gap-1">
                        <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-ping" />
                        Webcam Active
                      </span>
                    )}
                  </div>

                  <div className="relative w-full h-44 bg-slate-950 rounded-lg overflow-hidden border border-slate-800 flex items-center justify-center">
                    <video
                      ref={addVideoRef}
                      autoPlay
                      playsInline
                      muted
                      className={`w-full h-full object-cover ${isAddCameraActive ? 'block' : 'hidden'}`}
                    />

                    {!isAddCameraActive && (
                      <div className="text-center p-4 space-y-2">
                        <Video size={32} className="mx-auto text-slate-600" />
                        <p className="text-slate-400 text-xs">Webcam is paused</p>
                        <button
                          type="button"
                          onClick={() => startCamera(addVideoRef, addStreamRef, setIsAddCameraActive)}
                          className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-xs font-medium transition-colors cursor-pointer"
                        >
                          <Camera size={14} />
                          <span>Start Camera</span>
                        </button>
                      </div>
                    )}

                    {isAddCameraActive && (
                      <div className="absolute inset-0 pointer-events-none flex items-center justify-center">
                        <div className="w-32 h-40 border-2 border-dashed border-blue-400/60 rounded-full" />
                        {addBurstCount > 0 && (
                          <div className="absolute inset-0 bg-blue-600/30 backdrop-blur-xs flex items-center justify-center">
                            <span className="text-white font-bold text-base bg-blue-600 px-3 py-1 rounded-full shadow-lg animate-pulse">
                              Scanning {addBurstCount} / 5...
                            </span>
                          </div>
                        )}
                      </div>
                    )}
                  </div>

                  {isAddCameraActive && (
                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() => capturePhotoFromVideo(addVideoRef, setAddFaceImages)}
                        className="flex-1 min-w-[120px] inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-slate-800 hover:bg-slate-700 text-slate-100 rounded-md font-medium text-xs transition-colors cursor-pointer"
                      >
                        <Camera size={14} className="text-blue-400" />
                        <span>Capture Photo</span>
                      </button>
                      <button
                        type="button"
                        disabled={addBurstCount > 0}
                        onClick={() => handleBurstScan(addVideoRef, setAddFaceImages, setAddBurstCount)}
                        className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-md font-medium text-xs transition-colors disabled:opacity-50 cursor-pointer"
                      >
                        <Sparkles size={14} />
                        <span>{addBurstCount > 0 ? `Burst (${addBurstCount}/5)...` : 'Burst Scan (5 Photos)'}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => stopCamera(addVideoRef, addStreamRef, setIsAddCameraActive)}
                        className="px-2.5 py-2 text-slate-400 hover:text-slate-200 bg-slate-800 rounded-md text-xs cursor-pointer"
                        title="Stop Camera"
                      >
                        Stop
                      </button>
                    </div>
                  )}
                </div>

                <label className="flex items-start gap-2 text-[11px] text-slate-300 cursor-pointer">
                <input
                  type="checkbox"
                  checked={bioConsentGiven}
                  onChange={(e) => setBioConsentGiven(e.target.checked)}
                  className="mt-0.5 accent-blue-600"
                />
                <span>Explicit staff biometric consent verified before re-enrollment (Policy v1.0).</span>
              </label>

              {/* Thumbnail Previews */}
                {addFaceImages.length > 0 && (
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between text-[11px]">
                      <span className="text-slate-300 font-medium">
                        Captured Samples ({addFaceImages.length})
                      </span>
                      <button
                        type="button"
                        onClick={() => setAddFaceImages([])}
                        className="text-red-400 hover:text-red-300 text-[10px]"
                      >
                        Clear All
                      </button>
                    </div>

                    <div className="flex items-center gap-2 overflow-x-auto pb-1">
                      {addFaceImages.map((imgSrc, idx) => (
                        <div key={idx} className="relative shrink-0 w-14 h-14 rounded-md overflow-hidden border border-slate-700 group">
                          <img src={imgSrc} alt={`Capture ${idx + 1}`} className="w-full h-full object-cover" />
                          <button
                            type="button"
                            onClick={() => removeImageAt(idx, setAddFaceImages)}
                            className="absolute top-0.5 right-0.5 bg-red-600/80 hover:bg-red-600 text-white p-0.5 rounded-full opacity-80 group-hover:opacity-100"
                            title="Remove"
                          >
                            <Trash2 size={10} />
                          </button>
                        </div>
                      ))}
                    </div>

                    <div className="p-2 bg-emerald-500/10 border border-emerald-500/20 rounded-md flex items-center gap-2 text-emerald-400 text-[11px]">
                      <CheckCircle2 size={14} className="shrink-0" />
                      <span>{addFaceImages.length} sample(s) ready. Model will train immediately and be ready to predict upon creation.</span>
                    </div>
                  </div>
                )}
              </div>

              {/* Action Buttons */}
              <div className="pt-3 border-t border-slate-800 flex items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={() => {
                    stopCamera(addVideoRef, addStreamRef, setIsAddCameraActive);
                    setShowAddModal(false);
                  }}
                  className="px-3 py-2 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-300 font-medium transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submitting}
                  className="px-4 py-2 rounded-md bg-blue-600 hover:bg-blue-500 text-white font-medium disabled:opacity-50 transition-colors shadow-xs inline-flex items-center gap-2"
                >
                  {submitting ? (
                    <>
                      <Loader2 size={14} className="animate-spin" />
                      <span>{trainingMessage || 'Creating & Training...'}</span>
                    </>
                  ) : addFaceImages.length > 0 ? (
                    <>
                      <Sparkles size={14} />
                      <span>Create Staff & Train Model ({addFaceImages.length} Samples)</span>
                    </>
                  ) : (
                    <span>Create Staff Member</span>
                  )}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Biometric Status & Model Retraining Modal */}
      {showBioModal && selectedStaff && (
        <div 
          className="fixed inset-0 z-50 overflow-y-auto bg-slate-950/80 backdrop-blur-xs flex items-center justify-center p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="relative w-full max-w-lg bg-slate-900 border border-slate-800 rounded-xl p-6 shadow-xl space-y-4 max-h-[90vh] overflow-y-auto">
            <div className="flex items-center justify-between pb-3 border-b border-slate-800">
              <div className="flex items-center gap-2">
                <Fingerprint size={18} className="text-blue-500" />
                <h3 className="text-base font-semibold text-slate-100">Biometric Enrollment & Model Retraining</h3>
              </div>
              <button
                type="button"
                onClick={() => {
                  stopCamera(bioVideoRef, bioStreamRef, setIsBioCameraActive);
                  setShowBioModal(false);
                }}
                className="text-slate-400 hover:text-slate-200 p-1 rounded-md"
              >
                <X size={18} />
              </button>
            </div>

            <div className="p-3 bg-slate-950 border border-slate-800 rounded-lg flex items-center justify-between text-xs">
              <div>
                <div className="font-semibold text-slate-100">{selectedStaff.fullName} ({selectedStaff.staffCode})</div>
                <div className="text-slate-400 text-[11px] mt-0.5">{selectedStaff.department} • {selectedStaff.designation}</div>
              </div>
              <StatusBadge status={selectedStaff.biometricStatus} size="sm" />
            </div>

            {/* RETRAIN WITH NEW FACE SAMPLES */}
            <div className="space-y-3 pt-1">
              <div className="flex items-center justify-between">
                <span className="font-semibold text-slate-200 text-xs flex items-center gap-1.5">
                  <Camera size={14} className="text-blue-400" />
                  <span>Capture Face Photos & Retrain Model</span>
                </span>
                <span className="text-[10px] text-amber-400 bg-amber-500/10 border border-amber-500/20 px-2 py-0.5 rounded-full">
                  Updates Active AI Model
                </span>
              </div>

              {/* BIG SCREEN CAMERA STUDIO LAUNCH CARD */}
              <div className="bg-gradient-to-r from-blue-950/70 via-indigo-950/40 to-slate-900 border border-blue-500/30 rounded-xl p-3.5 flex flex-col sm:flex-row items-center justify-between gap-3 shadow-md">
                <div className="flex items-center gap-3">
                  <div className="w-10 h-10 rounded-lg bg-blue-600/20 border border-blue-500/40 flex items-center justify-center text-blue-400 shrink-0 shadow-inner">
                    <Maximize2 size={20} />
                  </div>
                  <div>
                    <h4 className="text-xs font-semibold text-slate-100 flex items-center gap-2">
                      <span>Big Screen Camera (100 Photos)</span>
                      <span className="px-1.5 py-0.5 rounded-full text-[9px] font-bold bg-emerald-500/20 text-emerald-400 border border-emerald-500/30">
                        Recommended
                      </span>
                    </h4>
                    <p className="text-[10px] text-slate-400 mt-0.5">
                      Opens full-screen camera studio with live pose guidance to capture 100 images like the Python model camera.
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => openBigCamera('bio')}
                  className="w-full sm:w-auto inline-flex items-center justify-center gap-1.5 px-3.5 py-2 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white font-medium text-xs rounded-lg shadow-md transition-all shrink-0 cursor-pointer"
                >
                  <Camera size={14} />
                  <span>Open Camera (100 Photos)</span>
                </button>
              </div>

              {/* Live Webcam Viewfinder Section (Camera Capture Only) */}
              <div className="space-y-2.5">
                <div className="flex items-center justify-between text-xs pb-1">
                  <span className="text-slate-300 font-medium flex items-center gap-1.5">
                    <Camera size={14} className="text-blue-400" />
                    <span>Live Webcam Capture</span>
                  </span>
                  {isBioCameraActive && (
                    <span className="text-[11px] text-emerald-400 flex items-center gap-1">
                      <span className="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-ping" />
                      Webcam Active
                    </span>
                  )}
                </div>

                <div className="relative w-full h-40 bg-slate-950 rounded-lg overflow-hidden border border-slate-800 flex items-center justify-center">
                  <video
                    ref={bioVideoRef}
                    autoPlay
                    playsInline
                    muted
                    className={`w-full h-full object-cover ${isBioCameraActive ? 'block' : 'hidden'}`}
                  />

                  {!isBioCameraActive && (
                    <div className="text-center p-3 space-y-2">
                      <Video size={28} className="mx-auto text-slate-600" />
                      <p className="text-slate-400 text-xs">Webcam paused</p>
                      <button
                        type="button"
                        onClick={() => startCamera(bioVideoRef, bioStreamRef, setIsBioCameraActive)}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded-md text-xs font-medium transition-colors cursor-pointer"
                      >
                        <Camera size={14} />
                        <span>Start Camera</span>
                      </button>
                    </div>
                  )}

                  {isBioCameraActive && (
                    <div className="absolute inset-0 pointer-events-none flex items-center justify-center">
                      <div className="w-28 h-36 border-2 border-dashed border-blue-400/60 rounded-full" />
                      {bioBurstCount > 0 && (
                        <div className="absolute inset-0 bg-blue-600/30 backdrop-blur-xs flex items-center justify-center">
                          <span className="text-white font-bold text-sm bg-blue-600 px-3 py-1 rounded-full shadow-lg animate-pulse">
                            Scanning {bioBurstCount} / 5...
                          </span>
                        </div>
                      )}
                    </div>
                  )}
                </div>

                {isBioCameraActive && (
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      onClick={() => capturePhotoFromVideo(bioVideoRef, setBioFaceImages)}
                      className="flex-1 min-w-[120px] inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-slate-800 hover:bg-slate-700 text-slate-100 rounded-md font-medium text-xs transition-colors cursor-pointer"
                    >
                      <Camera size={14} className="text-blue-400" />
                      <span>Capture Photo</span>
                    </button>
                    <button
                      type="button"
                      disabled={bioBurstCount > 0}
                      onClick={() => handleBurstScan(bioVideoRef, setBioFaceImages, setBioBurstCount)}
                      className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-md font-medium text-xs transition-colors disabled:opacity-50 cursor-pointer"
                    >
                      <Sparkles size={14} />
                      <span>{bioBurstCount > 0 ? `Burst (${bioBurstCount}/5)...` : 'Burst Scan (5 Photos)'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => stopCamera(bioVideoRef, bioStreamRef, setIsBioCameraActive)}
                      className="px-2.5 py-2 text-slate-400 hover:text-slate-200 bg-slate-800 rounded-md text-xs cursor-pointer"
                    >
                      Stop
                    </button>
                  </div>
                )}
              </div>

              <label className="flex items-start gap-2 text-[11px] text-slate-300 cursor-pointer">
                <input
                  type="checkbox"
                  checked={bioConsentGiven}
                  onChange={(e) => setBioConsentGiven(e.target.checked)}
                  className="mt-0.5 accent-blue-600"
                />
                <span>Explicit staff biometric consent verified before re-enrollment (Policy v1.0).</span>
              </label>

              {/* Thumbnail Previews */}
              {bioFaceImages.length > 0 && (
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between text-[11px]">
                    <span className="text-slate-300 font-medium">
                      Captured Photos ({bioFaceImages.length})
                    </span>
                    <button
                      type="button"
                      onClick={() => setBioFaceImages([])}
                      className="text-red-400 hover:text-red-300 text-[10px]"
                    >
                      Clear
                    </button>
                  </div>

                  <div className="flex items-center gap-2 overflow-x-auto pb-1">
                    {bioFaceImages.map((imgSrc, idx) => (
                      <div key={idx} className="relative shrink-0 w-12 h-12 rounded-md overflow-hidden border border-slate-700 group">
                        <img src={imgSrc} alt={`Capture ${idx + 1}`} className="w-full h-full object-cover" />
                        <button
                          type="button"
                          onClick={() => removeImageAt(idx, setBioFaceImages)}
                          className="absolute top-0.5 right-0.5 bg-red-600/80 hover:bg-red-600 text-white p-0.5 rounded-full opacity-80 group-hover:opacity-100"
                        >
                          <Trash2 size={10} />
                        </button>
                      </div>
                    ))}
                  </div>

                  <button
                    type="button"
                    disabled={bioRetraining}
                    onClick={handleEnrollBioFaces}
                    className="w-full py-2.5 px-4 bg-emerald-600 hover:bg-emerald-500 text-white rounded-md text-xs font-semibold transition-colors shadow-xs inline-flex items-center justify-center gap-2 disabled:opacity-50"
                  >
                    {bioRetraining ? (
                      <>
                        <Loader2 size={14} className="animate-spin" />
                        <span>Retraining FaceNet AI Model...</span>
                      </>
                    ) : (
                      <>
                        <Sparkles size={14} />
                        <span>Enroll & Retrain Model for {selectedStaff.firstName} ({bioFaceImages.length} Photos)</span>
                      </>
                    )}
                  </button>
                </div>
              )}
            </div>

            {/* SECURE DELETE & MANUAL STATUS OVERRIDE SECTION */}
            <div className="pt-3 border-t border-slate-800 space-y-3">
              <div className="flex items-center justify-between gap-2 bg-red-500/5 border border-red-500/20 rounded-lg p-3">
                <div>
                  <p className="text-xs font-semibold text-red-500">Delete Biometric Data</p>
                  <p className="text-[11px] text-slate-400">
                    Revokes enrollment and removes stored facial templates for {selectedStaff.staffCode}.
                  </p>
                </div>
                <button
                  type="button"
                  disabled={bioDeleting}
                  onClick={handleDeleteBiometric}
                  className="px-3 py-1.5 rounded-md bg-red-600 hover:bg-red-500 text-white text-xs font-medium disabled:opacity-50 cursor-pointer shrink-0"
                >
                  {bioDeleting ? 'Deleting...' : 'Delete Templates'}
                </button>
              </div>

              <details className="text-xs text-slate-400">
                <summary className="cursor-pointer hover:text-slate-200 font-medium mb-2">
                  Manual Status Settings (Advanced)
                </summary>

                <form onSubmit={handleUpdateBiometric} className="space-y-3 pt-2">
                  <div>
                    <label className="block text-slate-300 font-medium mb-1">Enrollment State</label>
                    <select
                      value={bioStatus}
                      onChange={(e) => setBioStatus(e.target.value)}
                      className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500 text-xs"
                    >
                      <option value="ENROLLED">ENROLLED (FaceNet Model Ready)</option>
                      <option value="NOT_ENROLLED">NOT ENROLLED</option>
                      <option value="PENDING_REVIEW">PENDING REVIEW</option>
                    </select>
                  </div>

                  <div>
                    <label className="block text-slate-300 font-medium mb-1">Face Crop Samples</label>
                    <input
                      type="number"
                      min="0"
                      max="1000"
                      value={bioSamples}
                      onChange={(e) => setBioSamples(e.target.value)}
                      className="w-full font-mono bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100 focus:outline-hidden focus:ring-1 focus:ring-blue-500 text-xs"
                    />
                  </div>

                  <div className="flex justify-end gap-2 pt-1">
                    <button
                      type="submit"
                      className="px-3 py-1.5 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-200 font-medium transition-colors text-xs"
                    >
                      Save Manual Status
                    </button>
                  </div>
                </form>
              </details>
            </div>
          </div>
        </div>
      )}

      {/* Edit Staff Modal */}
      {showEditModal && editingStaff && (
        <div
          className="fixed inset-0 z-50 overflow-y-auto bg-slate-950/80 backdrop-blur-xs flex items-start sm:items-center justify-center p-3 sm:p-4"
          role="dialog"
          aria-modal="true"
        >
          <div className="relative w-full max-w-lg my-4 max-h-[90vh] overflow-y-auto bg-slate-900 border border-slate-800 rounded-xl p-4 sm:p-6 shadow-xl space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-slate-800">
              <h3 className="text-base font-semibold text-slate-100">
                Edit Staff Profile ({editingStaff.staffCode})
              </h3>
              <button
                type="button"
                onClick={() => setShowEditModal(false)}
                className="text-slate-400 hover:text-slate-200 p-1 rounded-md cursor-pointer"
              >
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleEditStaff} className="space-y-3 text-xs">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">First Name</label>
                  <input
                    type="text"
                    required
                    value={editForm.firstName}
                    onChange={(e) => setEditForm({ ...editForm, firstName: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100"
                  />
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Last Name</label>
                  <input
                    type="text"
                    required
                    value={editForm.lastName}
                    onChange={(e) => setEditForm({ ...editForm, lastName: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100"
                  />
                </div>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Email</label>
                  <input
                    type="email"
                    required
                    value={editForm.email}
                    onChange={(e) => setEditForm({ ...editForm, email: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100"
                  />
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Mobile Number</label>
                  <input
                    type="tel"
                    required
                    value={editForm.mobileNumber}
                    onChange={(e) => setEditForm({ ...editForm, mobileNumber: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100"
                  />
                </div>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Department</label>
                  <select
                    value={editForm.department}
                    onChange={(e) => setEditForm({ ...editForm, department: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100"
                  >
                    {departmentsList.map((dept) => (
                      <option key={dept} value={dept}>{dept}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block text-slate-300 font-medium mb-1">Designation</label>
                  <select
                    value={editForm.designation}
                    onChange={(e) => setEditForm({ ...editForm, designation: e.target.value })}
                    className="w-full bg-slate-950 border border-slate-700 rounded-md px-3 py-2 text-slate-100"
                  >
                    {designationsList.map((desig) => (
                      <option key={desig} value={desig}>{desig}</option>
                    ))}
                  </select>
                </div>
              </div>
              <div className="pt-3 border-t border-slate-800 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowEditModal(false)}
                  className="px-3 py-2 rounded-md bg-slate-800 text-slate-200 font-medium cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={submitting}
                  className="px-4 py-2 rounded-md bg-blue-600 hover:bg-blue-500 text-white font-semibold disabled:opacity-50 cursor-pointer"
                >
                  {submitting ? 'Saving...' : 'Save Changes'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* BIG SCREEN CAMERA STUDIO MODAL (Python Model Camera Style: 100 Photos) */}
      {isBigCameraOpen && (
        <div 
          className="fixed inset-0 z-[70] bg-slate-950/95 backdrop-blur-md flex flex-col justify-between p-3 sm:p-6 overflow-hidden"
          role="dialog"
          aria-modal="true"
        >
          {/* Top Bar */}
          <div className="w-full max-w-5xl mx-auto flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-800 shrink-0">
            <div className="flex items-center gap-2.5 sm:gap-3 min-w-0 flex-1">
              <div className="p-2 rounded-lg bg-blue-600/20 text-blue-400 border border-blue-500/30 shrink-0">
                <Maximize2 size={20} />
              </div>
              <div className="min-w-0">
                <h3 className="text-sm sm:text-lg font-bold text-slate-100 flex flex-wrap items-center gap-1.5 sm:gap-2">
                  <span>FaceNet Biometric Camera Studio</span>
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-mono font-bold bg-blue-500/20 text-blue-400 border border-blue-500/30 shrink-0">
                    100 Photos Auto-Scan
                  </span>
                </h3>
                <p className="text-xs text-slate-400 truncate">
                  Target: {bigCameraTarget === 'add' ? (formData.firstName ? `${formData.firstName} ${formData.lastName} (${formData.staffCode || 'NEW'})` : 'New Staff Member') : `${selectedStaff?.fullName} (${selectedStaff?.staffCode})`}
                </p>
              </div>
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={closeBigCamera}
                className="p-2 rounded-lg text-slate-400 hover:text-slate-100 hover:bg-slate-800 transition-colors"
                title="Close Camera Studio"
              >
                <X size={22} />
              </button>
            </div>
          </div>

          {/* Center Stage & Viewfinder */}
          <div className="w-full max-w-5xl mx-auto flex-1 flex flex-col items-center justify-center py-2 space-y-3 min-h-0">
            {/* Stage Guidance Banner (Matching Python INSTRUCTION_STAGES) */}
            {(() => {
              const stage = getStageInfo(scanCount);
              return (
                <div className={`w-full max-w-3xl px-4 py-2 rounded-xl bg-gradient-to-r ${stage.color} border flex items-center justify-between transition-all duration-300 shadow-md shrink-0`}>
                  <div className="flex items-center gap-3">
                    <span className={`px-2.5 py-1 rounded-md text-xs font-mono font-bold border ${stage.badge}`}>
                      STAGE {stage.stageNum}
                    </span>
                    <div>
                      <div className="text-sm font-bold tracking-wide uppercase">{stage.title}</div>
                      <div className="text-xs text-slate-300 hidden sm:block">{stage.subtitle}</div>
                    </div>
                  </div>
                  <div className="text-right">
                    <span className="text-base font-black font-mono tracking-wider">{scanCount}</span>
                    <span className="text-xs text-slate-400 font-mono"> / 100</span>
                  </div>
                </div>
              );
            })()}

            {/* Large HD Video Viewfinder */}
            <div className="relative w-full max-w-3xl flex-1 max-h-[56vh] bg-black rounded-2xl overflow-hidden border-2 border-slate-700 shadow-[0_0_50px_rgba(37,99,235,0.2)] flex items-center justify-center">
              <video
                ref={bigVideoRef}
                autoPlay
                playsInline
                muted
                className={`w-full h-full object-cover transform -scale-x-100 ${bigCameraActive ? 'block' : 'hidden'}`}
              />

              {!bigCameraActive && (
                <div className="text-center p-6 space-y-3">
                  <Video size={48} className="mx-auto text-slate-600 animate-pulse" />
                  <p className="text-slate-300 text-sm font-medium">Initializing High-Definition Webcam...</p>
                </div>
              )}

              {/* Shutter Flash Effect */}
              {shutterFlash && (
                <div className="absolute inset-0 bg-white/70 pointer-events-none transition-opacity duration-75" />
              )}

              {/* Sci-Fi HUD Face Overlay & Target Reticle */}
              {bigCameraActive && (
                <div className="absolute inset-0 pointer-events-none flex flex-col items-center justify-center p-4">
                  {/* Top HUD Badges */}
                  <div className="absolute top-3 left-4 flex items-center gap-2">
                    <span className="flex h-2.5 w-2.5 relative">
                      <span className={`animate-ping absolute inline-flex h-full w-full rounded-full ${autoScanning ? 'bg-red-400' : 'bg-emerald-400'} opacity-75`}></span>
                      <span className={`relative inline-flex rounded-full h-2.5 w-2.5 ${autoScanning ? 'bg-red-500' : 'bg-emerald-500'}`}></span>
                    </span>
                    <span className="text-[11px] font-mono uppercase tracking-wider text-slate-300 bg-slate-900/80 px-2 py-0.5 rounded border border-slate-700">
                      {autoScanning ? 'REC ● SCANNING' : 'LIVE ● READY'}
                    </span>
                  </div>

                  <div className="absolute top-3 right-4">
                    <span className="text-[11px] font-mono text-cyan-400 bg-slate-900/80 px-2 py-0.5 rounded border border-cyan-500/30">
                      HD 720P
                    </span>
                  </div>

                  {/* Face Positioning Oval Guide */}
                  {(() => {
                    const stage = getStageInfo(scanCount);
                    return (
                      <div className={`relative w-44 sm:w-56 h-60 sm:h-72 border-2 border-dashed ${stage.ringColor} rounded-[50%] transition-colors duration-300 flex items-center justify-center shadow-[0_0_25px_rgba(6,182,212,0.3)]`}>
                        {/* Scanning Laser Line */}
                        {autoScanning && (
                          <div className={`absolute left-0 right-0 h-0.5 ${stage.laserColor} shadow-[0_0_12px_#38bdf8] animate-pulse`} />
                        )}
                        {/* Center Crosshairs */}
                        <div className="w-4 h-0.5 bg-slate-400/40 absolute"></div>
                        <div className="h-4 w-0.5 bg-slate-400/40 absolute"></div>
                      </div>
                    );
                  })()}

                  {/* Viewfinder Corners */}
                  <div className="absolute top-5 left-5 w-6 h-6 border-t-2 border-l-2 border-cyan-400"></div>
                  <div className="absolute top-5 right-5 w-6 h-6 border-t-2 border-r-2 border-cyan-400"></div>
                  <div className="absolute bottom-5 left-5 w-6 h-6 border-b-2 border-l-2 border-cyan-400"></div>
                  <div className="absolute bottom-5 right-5 w-6 h-6 border-b-2 border-r-2 border-cyan-400"></div>
                </div>
              )}
            </div>

            {/* Progress Bar */}
            <div className="w-full max-w-3xl space-y-1 shrink-0">
              <div className="flex items-center justify-between text-xs font-mono">
                <span className="text-slate-400">Scan Progress ({scanCount} / 100 images)</span>
                <span className="text-cyan-400 font-bold">{Math.round((scanCount / 100) * 100)}%</span>
              </div>
              <div className="w-full h-2.5 bg-slate-800 rounded-full overflow-hidden border border-slate-700/60 p-0.5">
                <div
                  className="h-full bg-gradient-to-r from-blue-500 via-cyan-400 to-emerald-400 rounded-full transition-all duration-150"
                  style={{ width: `${Math.min(100, Math.round((scanCount / 100) * 100))}%` }}
                />
              </div>
            </div>
          </div>

          {/* Bottom Controls & Live Filmstrip */}
          <div className="w-full max-w-5xl mx-auto space-y-3 pt-2 border-t border-slate-800 shrink-0">
            {/* Live Captured Filmstrip */}
            {capturedBatch.length > 0 && (
              <div className="flex items-center gap-1.5 overflow-x-auto py-1 px-1 scrollbar-thin">
                <span className="text-[10px] text-slate-500 font-mono shrink-0 mr-1 uppercase">
                  Filmstrip ({capturedBatch.length}):
                </span>
                {capturedBatch.slice(-15).map((img, idx) => (
                  <div key={idx} className="w-10 h-10 rounded border border-slate-700 overflow-hidden shrink-0 shadow-sm">
                    <img src={img} alt="Capture" className="w-full h-full object-cover" />
                  </div>
                ))}
              </div>
            )}

            {/* Actions Bar */}
            <div className="flex flex-col sm:flex-row sm:flex-wrap sm:items-center sm:justify-between gap-2.5 sm:gap-3">
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={resetCapturedBatch}
                  disabled={capturedBatch.length === 0}
                  className="flex-1 sm:flex-initial inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-300 rounded-lg text-xs font-medium transition-colors"
                >
                  <RotateCcw size={14} />
                  <span>Reset / Retake</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    const img = triggerBigCameraCapture();
                    if (img && scanCount < 100) {
                      setCapturedBatch((prev) => [...prev, img]);
                      setScanCount((prev) => prev + 1);
                    }
                  }}
                  disabled={scanCount >= 100}
                  className="flex-1 sm:flex-initial inline-flex items-center justify-center gap-1.5 px-3 py-2 bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 rounded-lg text-xs font-medium transition-colors"
                >
                  <Camera size={14} className="text-blue-400" />
                  <span>Single Shot</span>
                </button>
              </div>

              <div className="flex flex-col sm:flex-row sm:items-center gap-2 sm:gap-3">
                {/* 100 Auto Scan Trigger Button */}
                {!autoScanning ? (
                  <button
                    type="button"
                    onClick={start100AutoScan}
                    disabled={scanCount >= 100}
                    className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-5 py-2.5 bg-gradient-to-r from-blue-600 via-indigo-600 to-cyan-600 hover:from-blue-500 hover:to-cyan-500 disabled:opacity-50 text-white rounded-xl text-xs sm:text-sm font-bold shadow-lg shadow-blue-500/25 transition-all cursor-pointer"
                  >
                    <Play size={16} className="fill-white" />
                    <span>{scanCount === 0 ? 'Start 100-Photo Auto Scan' : `Resume Auto Scan (${scanCount}/100)`}</span>
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={stopAutoScan}
                    className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-5 py-2.5 bg-amber-600 hover:bg-amber-500 text-white rounded-xl text-xs sm:text-sm font-bold shadow-lg shadow-amber-500/25 transition-all cursor-pointer animate-pulse"
                  >
                    <Square size={16} className="fill-white" />
                    <span>Pause Scan ({scanCount} / 100)</span>
                  </button>
                )}

                {/* Save & Use Photos */}
                <button
                  type="button"
                  onClick={handleApplyCapturedPhotos}
                  disabled={capturedBatch.length === 0}
                  className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-5 py-2.5 bg-emerald-600 hover:bg-emerald-500 disabled:opacity-40 text-white rounded-xl text-xs sm:text-sm font-bold shadow-lg shadow-emerald-500/25 transition-all cursor-pointer"
                >
                  <Check size={16} />
                  <span>Save & Use {capturedBatch.length} Photos</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
