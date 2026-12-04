@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package roomify

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUUID
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.*

fun makeRoomifyScreen(lecturer: Boolean): UIViewController = RoomifyScreen(lecturer)

private class RoomifyScreen(private val lecturer: Boolean) : UIViewController(nibName = null, bundle = null) {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val classField = UITextField()
    private val matricField = UITextField()
    private val activity = UILabel()
    private val studentRadio by lazy { StudentBluetooth(::status) }
    private val lecturerRadio by lazy { LecturerBluetooth(::status, ::save) }
    private val recordsFormat = ListSerializer(CheckIn.serializer())
    private var shareButton: UIButton? = null

    override fun viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.systemBackgroundColor
        val scroll = UIScrollView()
        val stack = UIStackView()
        stack.axis = UILayoutConstraintAxisVertical
        stack.spacing = 12.0
        scroll.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag
        listOf(scroll, stack).forEach { it.translatesAutoresizingMaskIntoConstraints = false }
        view.addSubview(scroll)
        scroll.addSubview(stack)
        val safe = view.safeAreaLayoutGuide
        val content = scroll.contentLayoutGuide
        NSLayoutConstraint.activateConstraints(listOf(
            scroll.topAnchor.constraintEqualToAnchor(safe.topAnchor),
            scroll.bottomAnchor.constraintEqualToAnchor(safe.bottomAnchor),
            scroll.leadingAnchor.constraintEqualToAnchor(safe.leadingAnchor),
            scroll.trailingAnchor.constraintEqualToAnchor(safe.trailingAnchor),
            stack.topAnchor.constraintEqualToAnchor(content.topAnchor, constant = 24.0),
            stack.bottomAnchor.constraintEqualToAnchor(content.bottomAnchor, constant = -24.0),
            stack.leadingAnchor.constraintEqualToAnchor(content.leadingAnchor, constant = 24.0),
            stack.trailingAnchor.constraintEqualToAnchor(content.trailingAnchor, constant = -24.0),
            stack.widthAnchor.constraintEqualToAnchor(scroll.frameLayoutGuide.widthAnchor, constant = -48.0),
        ))
        stack.addArrangedSubview(label(if (lecturer) "Roomify · Lecturer" else "Roomify · Student", UIFontTextStyleSubheadline))
        stack.addArrangedSubview(label(if (lecturer) "Open a class" else "Class check-in", UIFontTextStyleLargeTitle))
        val hint = if (lecturer) "Tell students your class ID. Keep Roomify open during check-in."
        else "Enter your details and stay near your lecturer to check in."
        stack.addArrangedSubview(label(hint, UIFontTextStyleSubheadline))
        stack.addArrangedSubview(label("Class ID", UIFontTextStyleHeadline))
        configureField(classField, "e.g. EEE450", "class")
        stack.addArrangedSubview(classField)
        if (lecturer) {
            stack.addArrangedSubview(button("Open class", primary = true) { openClass() })
            stack.addArrangedSubview(button("View saved records") { viewRecords() })
            val share = button("Share records") { shareRecords() }
            shareButton = share
            stack.addArrangedSubview(share)
        } else {
            stack.addArrangedSubview(label("Matric number", UIFontTextStyleHeadline))
            configureField(matricField, "e.g. EEG/2022/010", "matric")
            stack.addArrangedSubview(matricField)
            stack.addArrangedSubview(button("Send check-in", primary = true) { confirmCheckIn() })
        }
        stack.addArrangedSubview(label("Activity", UIFontTextStyleHeadline))
        activity.font = UIFont.preferredFontForTextStyle(UIFontTextStyleBody)
        activity.adjustsFontForContentSizeCategory = true
        activity.numberOfLines = 0
        status("Ready.")
        stack.addArrangedSubview(activity)
        stack.addArrangedSubview(button(if (lecturer) "Close class" else "Stop current attempt") {
            if (lecturer) lecturerRadio.stop() else studentRadio.stop()
            status("Stopped.")
        })
    }

    private fun label(value: String, style: String) = UILabel().apply {
        text = value
        font = UIFont.preferredFontForTextStyle(style)
        adjustsFontForContentSizeCategory = true
        numberOfLines = 0
    }

    private fun configureField(field: UITextField, hint: String, key: String) {
        field.placeholder = hint
        field.accessibilityLabel = if (key == "class") "Class ID" else "Matric number"
        field.text = defaults.stringForKey(key)
        field.borderStyle = UITextBorderStyleRoundedRect
        field.autocorrectionType = UITextAutocorrectionTypeNo
        field.autocapitalizationType = UITextAutocapitalizationTypeAllCharacters
        field.font = UIFont.preferredFontForTextStyle(UIFontTextStyleBody)
        field.adjustsFontForContentSizeCategory = true
        field.heightAnchor.constraintGreaterThanOrEqualToConstant(48.0).active = true
    }

    private fun button(title: String, primary: Boolean = false, action: () -> Unit): UIButton {
        val button = UIButton.buttonWithType(UIButtonTypeSystem)
        button.configuration = (if (primary) UIButtonConfiguration.filledButtonConfiguration()
        else UIButtonConfiguration.borderedButtonConfiguration()).apply {
            this.title = title
            baseForegroundColor = if (primary) UIColor.systemBackgroundColor else UIColor.labelColor
            if (primary) baseBackgroundColor = UIColor.labelColor
        }
        button.heightAnchor.constraintGreaterThanOrEqualToConstant(48.0).active = true
        button.addAction(UIAction.actionWithHandler { action() }, forControlEvents = UIControlEventTouchUpInside)
        return button
    }

    private fun status(message: String) { activity.text = message }

    private fun selectedClass(): String? {
        val id = classField.text.orEmpty().trim().uppercase()
        if (CheckIn.classFormat.matches(id)) return id
        status("Enter a class ID using 1–24 letters, digits, underscores or hyphens.")
        return null
    }

    private fun openClass() {
        val id = selectedClass() ?: return
        view.endEditing(true)
        defaults.setObject(id, forKey = "class")
        lecturerRadio.open(id)
    }

    private fun confirmCheckIn() {
        val id = selectedClass() ?: return
        val matric = matricField.text.orEmpty().trim().uppercase()
        if (!CheckIn.matricFormat.matches(matric)) {
            status("Enter a matric number like EEG/2022/010.")
            return
        }
        view.endEditing(true)
        val dialog = UIAlertController.alertControllerWithTitle(
            "Send check-in?",
            message = "Your matric number, class ID, timestamp and app ID are sent directly over Bluetooth. This pilot does not encrypt or authenticate check-ins.",
            preferredStyle = UIAlertControllerStyleAlert,
        )
        dialog.addAction(UIAlertAction.actionWithTitle("Cancel", style = UIAlertActionStyleCancel, handler = null))
        dialog.addAction(UIAlertAction.actionWithTitle("Agree and send", style = UIAlertActionStyleDefault) {
            val device = defaults.stringForKey("device") ?: NSUUID().UUIDString.lowercase().replace("-", "")
                .also { defaults.setObject(it, forKey = "device") }
            defaults.setObject(id, forKey = "class")
            defaults.setObject(matric, forKey = "matric")
            studentRadio.send(CheckIn(matric, id, device, (NSDate().timeIntervalSince1970 * 1000).toLong()))
        })
        presentViewController(dialog, animated = true, completion = null)
    }

    private fun file(id: String) = "${NSHomeDirectory()}/Library/roomify-$id.json"

    private fun records(id: String): List<CheckIn> {
        val data = NSData.dataWithContentsOfFile(file(id)) ?: return emptyList()
        return Json.decodeFromString(recordsFormat, data.toBytes().decodeToString())
    }

    private fun save(record: CheckIn): Boolean = runCatching {
        val previous = records(record.classId)
        if (record in previous) return true
        if (previous.size >= 5000) return false
        val bytes = Json.encodeToString(recordsFormat, previous + record).encodeToByteArray()
        if (!bytes.toData().writeToFile(file(record.classId), atomically = true)) return false
        status("Saved check-in: ${record.matric} (class ${record.classId}).")
        true
    }.getOrDefault(false)

    private fun viewRecords() {
        val id = selectedClass() ?: return
        val saved = runCatching { records(id) }.getOrElse { status("Could not read saved records."); return }
        val latest = saved.takeLast(20).asReversed().joinToString("\n") { it.matric }
        val dialog = UIAlertController.alertControllerWithTitle(
            "Saved records · $id", message = "${saved.size} check-ins. Latest:\n$latest",
            preferredStyle = UIAlertControllerStyleAlert,
        )
        dialog.addAction(UIAlertAction.actionWithTitle("Close", style = UIAlertActionStyleCancel, handler = null))
        presentViewController(dialog, animated = true, completion = null)
    }

    private fun shareRecords() {
        val id = selectedClass() ?: return
        val saved = runCatching { records(id) }.getOrElse { status("Could not read saved records."); return }
        if (saved.isEmpty()) { status("No saved records for $id."); return }
        val share = UIActivityViewController(
            activityItems = listOf(Json.encodeToString(recordsFormat, saved)), applicationActivities = null,
        )
        share.popoverPresentationController?.sourceView = shareButton
        presentViewController(share, animated = true, completion = null)
    }
}
