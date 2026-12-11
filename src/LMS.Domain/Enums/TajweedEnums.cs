namespace LMS.Domain.Enums;

/// <summary>The two stages of the Quran with Tajweed path: Noorani Qaida first, then the Qur'an.</summary>
public enum TajweedTrack
{
    Qaida = 0,
    Quran = 1,
}

/// <summary>Where one student stands on one piece of Tajweed homework.</summary>
public enum TajweedAssignmentStatus
{
    Assigned = 0,   // set by the teacher, not opened yet
    Practised = 1,  // the student listened and marked it practised
    Submitted = 2,  // the student sent their own recording for review
    Reviewed = 3,   // the teacher gave feedback
}
