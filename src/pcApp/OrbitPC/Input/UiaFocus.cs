using System.Windows.Automation;

namespace OrbitPC.Input;

public enum FocusTarget
{
    None,
    Editable,
    Password,
}

/// <summary>
/// Classifies the focused UI Automation element before inserting dictated text.
/// Password fields are refused; a non-editable focus falls back to the clipboard.
/// </summary>
public static class UiaFocus
{
    public static FocusTarget ClassifyFocused()
    {
        try
        {
            var focused = AutomationElement.FocusedElement;
            if (focused is null) return FocusTarget.None;
            if (focused.Current.IsPassword) return FocusTarget.Password;

            // ValuePattern covers edit boxes, editable combo boxes and rich
            // editors in one place, and exposes read-only state.
            if (focused.TryGetCurrentPattern(ValuePattern.Pattern, out var pattern))
            {
                return ((ValuePattern)pattern).Current.IsReadOnly
                    ? FocusTarget.None
                    : FocusTarget.Editable;
            }

            var type = focused.Current.ControlType;
            if (type == ControlType.Edit || type == ControlType.Document)
                return FocusTarget.Editable;

            if (focused.TryGetCurrentPattern(TextPattern.Pattern, out _)) return FocusTarget.Editable;
            return FocusTarget.None;
        }
        catch
        {
            // UIA can fail on protected or closing windows. Copying is the safe fallback.
            return FocusTarget.None;
        }
    }
}
