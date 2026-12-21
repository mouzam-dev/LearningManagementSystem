import SwiftUI

// The person in the 2D Animation lessons of Learn Salah, drawn from joints and bones. A pose is a set of angles, so
// moving from one to the next bends the limbs instead of stretching them. Seen from the side, facing the qibla on
// the right. The face is left blank on purpose.

/// Points in a square from 0 to 1, with the ground at `SalahPose.ground`. Angles are in degrees: 0 is towards the
/// qibla and 90 is up.
struct SalahPose: Equatable {
    static let ground = 0.92
    private static let shinLength = 0.19, thighLength = 0.20, torsoLength = 0.29, headLength = 0.095
    private static let upperArm = 0.15, forearm = 0.145, footLength = 0.06

    var ankle: CGPoint
    var foot: Double
    var shin: Double
    var thigh: Double
    var torso: Double
    var head: Double
    /// The arm on this side, which is the right arm, and the other.
    var arm = (upper: -88.0, lower: -84.0)
    var armF = (upper: -92.0, lower: -88.0)
    /// The face: 1 towards us (the person's right), -1 away (their left).
    var turn = 0.0
    /// The index finger of the right hand: 0 folded, 1 raised.
    var finger = 0.0
    /// How long the arms look from the side: shorter when the elbows point out towards us.
    var armLength = 1.0
    /// How much the far foot stays on the floor while the near one is lifted.
    var lift = 0.0
    /// The tap of wudu: 1 when it runs.
    var tap = 0.0

    enum Joint: String { case head, hand, elbow, hip, knee, foot }

    static func == (a: SalahPose, b: SalahPose) -> Bool { a.values == b.values && a.ankle == b.ankle }

    private var values: [Double] {
        [foot, shin, thigh, torso, head, arm.upper, arm.lower, armF.upper, armF.lower, turn, finger, armLength, lift, tap]
    }

    // MARK: Joints

    private static func step(_ from: CGPoint, _ angle: Double, _ length: Double) -> CGPoint {
        CGPoint(x: from.x + cos(angle * .pi / 180) * length, y: from.y - sin(angle * .pi / 180) * length)
    }

    var toe: CGPoint { Self.step(ankle, foot, Self.footLength) }
    var knee: CGPoint { Self.step(ankle, shin, Self.shinLength) }
    var hip: CGPoint { Self.step(knee, thigh, Self.thighLength) }
    var neck: CGPoint { Self.step(hip, torso, Self.torsoLength) }
    var shoulder: CGPoint { Self.step(hip, torso, Self.torsoLength - 0.035) }
    var headCenter: CGPoint { Self.step(neck, head, Self.headLength) }
    var elbow: CGPoint { Self.step(shoulder, arm.upper, Self.upperArm * armLength) }
    var hand: CGPoint { Self.step(elbow, arm.lower, Self.forearm * armLength) }
    var elbowF: CGPoint { Self.step(shoulder, armF.upper, Self.upperArm * armLength) }
    var handF: CGPoint { Self.step(elbowF, armF.lower, Self.forearm * armLength) }

    func point(_ joint: Joint) -> CGPoint {
        switch joint {
        case .head: headCenter
        case .hand: hand
        case .elbow: elbow
        case .hip: hip
        case .knee: knee
        case .foot: toe
        }
    }

    /// The angles that bring a hand to a point, with the elbow on one side or the other of the line to it.
    private func reach(_ target: CGPoint, elbowUp: Bool = false) -> (upper: Double, lower: Double) {
        let from = shoulder, first = Self.upperArm * armLength, second = Self.forearm * armLength
        let dx = target.x - from.x, dy = from.y - target.y
        let far = min(max(hypot(dx, dy), 0.02), first + second - 0.001)
        let along = atan2(dy, dx)
        let cosine = (first * first + far * far - second * second) / (2 * first * far)
        let bend = acos(min(1, max(-1, cosine)))
        let upper = along + (elbowUp ? bend : -bend)
        let elbow = Self.step(from, upper * 180 / .pi, first)
        let end = CGPoint(x: from.x + cos(along) * far, y: from.y - sin(along) * far)
        return (upper * 180 / .pi, atan2(elbow.y - end.y, end.x - elbow.x) * 180 / .pi)
    }

    private func reaching(_ target: CGPoint, far: CGPoint? = nil, elbowUp: Bool = false) -> SalahPose {
        var pose = self
        pose.arm = reach(target, elbowUp: elbowUp)
        pose.armF = reach(far ?? CGPoint(x: target.x + 0.012, y: target.y - 0.006), elbowUp: elbowUp)
        return pose
    }

    // MARK: Between two poses

    static func between(_ a: SalahPose, _ b: SalahPose, _ t: Double) -> SalahPose {
        if t <= 0 { return a }
        if t >= 1 { return b }
        func mix(_ x: Double, _ y: Double) -> Double { x + (y - x) * t }
        /// The short way round.
        func turn(_ x: Double, _ y: Double) -> Double {
            var by = (y - x).truncatingRemainder(dividingBy: 360)
            if by > 180 { by -= 360 } else if by < -180 { by += 360 }
            return x + by * t
        }
        var pose = a
        pose.ankle = CGPoint(x: mix(a.ankle.x, b.ankle.x), y: mix(a.ankle.y, b.ankle.y))
        pose.foot = turn(a.foot, b.foot)
        pose.shin = turn(a.shin, b.shin)
        pose.thigh = turn(a.thigh, b.thigh)
        pose.torso = turn(a.torso, b.torso)
        pose.head = turn(a.head, b.head)
        pose.arm = (turn(a.arm.upper, b.arm.upper), turn(a.arm.lower, b.arm.lower))
        pose.armF = (turn(a.armF.upper, b.armF.upper), turn(a.armF.lower, b.armF.lower))
        pose.turn = mix(a.turn, b.turn)
        pose.finger = mix(a.finger, b.finger)
        pose.armLength = mix(a.armLength, b.armLength)
        pose.lift = mix(a.lift, b.lift)
        pose.tap = mix(a.tap, b.tap)
        // Nothing goes through the floor on the way.
        let lowest = max(pose.knee.y, pose.ankle.y, pose.hand.y, pose.headCenter.y + 0.05)
        if lowest > ground { pose.ankle.y -= lowest - ground }
        return pose
    }

    // MARK: The poses

    private static let standing = SalahPose(ankle: CGPoint(x: 0.34, y: 0.895), foot: -14, shin: 90, thigh: 90, torso: 90, head: 88)
    private static let sitting = SalahPose(ankle: CGPoint(x: 0.24, y: 0.875), foot: -52, shin: -2, thigh: 157, torso: 88, head: 84)
        .reaching(CGPoint(x: 0.365, y: 0.795))
    private static let sittingWoman = SalahPose(ankle: CGPoint(x: 0.255, y: 0.892), foot: -165, shin: 2, thigh: 160, torso: 88, head: 84)
        .reaching(CGPoint(x: 0.36, y: 0.80))

    // Wudu is made sitting on a low stool in front of a tap.
    static let seat = CGPoint(x: 0.27, y: 0.775)
    static let spout = CGPoint(x: 0.575, y: 0.60)

    static let seated = seated()

    private static func seated(ankle: CGPoint = CGPoint(x: 0.45, y: 0.895), torso: Double = 84, head: Double = 76) -> SalahPose {
        // The knee that joins this ankle to the seat.
        let dx = seat.x - ankle.x, dy = ankle.y - seat.y
        let far = min(hypot(dx, dy), shinLength + thighLength - 0.001)
        let cosine = (shinLength * shinLength + far * far - thighLength * thighLength) / (2 * shinLength * far)
        let shin = (atan2(dy, dx) - acos(min(1, max(-1, cosine)))) * 180 / .pi
        let knee = step(ankle, shin, shinLength)
        let thigh = atan2(knee.y - seat.y, seat.x - knee.x) * 180 / .pi
        return SalahPose(ankle: ankle, foot: -14, shin: shin, thigh: thigh, torso: torso, head: head)
            .reaching(CGPoint(x: 0.44, y: 0.69))
    }

    /// The two ends of the movement of a wudu step. The figure goes back and forth between them.
    static func wudu(_ name: String) -> (SalahPose, SalahPose)? {
        /// Both hands taking water from the tap.
        var scoop = seated(torso: 74, head: 62).reaching(CGPoint(x: 0.565, y: 0.675))
        scoop.tap = 1
        switch name {
        case "wudu_sit":
            return (seated(), seated())
        case "wash_hands":
            var rub = seated(torso: 74, head: 60).reaching(CGPoint(x: 0.555, y: 0.685), far: CGPoint(x: 0.59, y: 0.668))
            rub.tap = 1
            return (scoop, rub)
        case "rinse_mouth":
            return (seated(head: 82).reaching(CGPoint(x: 0.375, y: 0.445), far: CGPoint(x: 0.43, y: 0.69)), scoop)
        case "rinse_nose":
            return (seated(head: 88).reaching(CGPoint(x: 0.375, y: 0.415), far: CGPoint(x: 0.43, y: 0.69)), scoop)
        case "wash_face":
            return (seated(head: 76).reaching(CGPoint(x: 0.385, y: 0.425), far: CGPoint(x: 0.395, y: 0.40)), scoop)
        case "wash_arms":
            // The right arm first: the left hand rubs it from the wrist to the elbow.
            let lean = seated(torso: 70, head: 58)
            var wrist = lean.reaching(CGPoint(x: 0.615, y: 0.665), far: CGPoint(x: 0.575, y: 0.655))
            var elbow = lean.reaching(CGPoint(x: 0.615, y: 0.665), far: CGPoint(x: 0.49, y: 0.655))
            wrist.tap = 1
            elbow.tap = 1
            return (wrist, elbow)
        case "masah_head":
            let front = seated(head: 80).reaching(CGPoint(x: 0.360, y: 0.352), far: CGPoint(x: 0.373, y: 0.358))
            let back = seated(head: 76).reaching(CGPoint(x: 0.294, y: 0.342), far: CGPoint(x: 0.308, y: 0.344))
            return (front, back)
        case "wash_feet":
            // One foot is lifted to the water and the other stays on the floor.
            var lean = seated(ankle: CGPoint(x: 0.555, y: 0.805), torso: 62, head: 42)
            lean.lift = 1
            var toes = lean.reaching(CGPoint(x: 0.590, y: 0.775), far: CGPoint(x: 0.572, y: 0.790))
            var heel = lean.reaching(CGPoint(x: 0.535, y: 0.768), far: CGPoint(x: 0.555, y: 0.780))
            toes.tap = 1
            heel.tap = 1
            return (toes, heel)
        case "wudu_dua":
            let pose = seated(head: 88).reaching(CGPoint(x: 0.45, y: 0.50))
            return (pose, pose)
        default:
            return nil
        }
    }

    static func named(_ name: String, woman: Bool) -> SalahPose {
        if let (pose, _) = wudu(name) { return pose }
        let sitting = woman ? sittingWoman : sitting
        var pose = standing
        switch name {
        case "takbeer":
            return standing.reaching(woman ? CGPoint(x: 0.425, y: 0.205) : CGPoint(x: 0.415, y: 0.125))
        case "qiyam":
            pose.head = 72 // looking at the place of sajdah
            return pose.reaching(woman ? CGPoint(x: 0.415, y: 0.325) : CGPoint(x: 0.415, y: 0.455))
        case "ruku":
            if woman {
                pose.shin = 86; pose.thigh = 98; pose.torso = 30; pose.head = 14
                return pose.reaching(CGPoint(x: 0.40, y: 0.675))
            }
            pose.shin = 91; pose.thigh = 95; pose.torso = 2; pose.head = -3
            return pose.reaching(CGPoint(x: 0.365, y: 0.695))
        case "sajdah":
            if woman {
                pose = SalahPose(ankle: CGPoint(x: 0.24, y: 0.885), foot: 180, shin: -1, thigh: 140, torso: -17, head: -10)
                pose.arm = (-150, 0)
                pose.armF = (-148, -1)
                pose.armLength = 0.80
                return pose
            }
            // The elbows are raised and point out to the sides.
            pose = SalahPose(ankle: CGPoint(x: 0.24, y: 0.86), foot: -58, shin: -11, thigh: 94, torso: -31, head: -8)
            pose.armLength = 0.45
            return pose.reaching(CGPoint(x: 0.735, y: 0.900))
        case "jalsa":
            return sitting
        case "tashahhud":
            pose = sitting
            pose.finger = 1
            return pose
        case "salam_right", "salam_left":
            pose = sitting
            pose.turn = name == "salam_right" ? 1 : -1
            return pose
        case "dua":
            return sitting.reaching(CGPoint(x: 0.40, y: 0.585))
        default:
            return standing
        }
    }
}

/// Who is shown, and in what clothes.
struct SalahPerson: Equatable {
    var woman: Bool
    var child = false

    /// Children are drawn smaller, with a larger head.
    var size: Double { child ? 0.76 : 1 }

    /// How the figure is placed in the picture. The wudu scene is lower than a standing person, so it is drawn closer.
    func placing(washing: Bool) -> CGAffineTransform {
        let ground = SalahPose.ground
        guard washing else { return CGAffineTransform(a: size, b: 0, c: 0, d: size, tx: 0.34 * (1 - size), ty: ground * (1 - size)) }
        let zoom = child ? 1.16 : 1.3
        return CGAffineTransform(a: zoom, b: 0, c: 0, d: zoom, tx: 0.5 - 0.47 * zoom, ty: ground * (1 - zoom))
    }

    let skin = Color(red: 0.87, green: 0.68, blue: 0.53)
    let skinFar = Color(red: 0.76, green: 0.57, blue: 0.43)
    let hair = Color(red: 0.20, green: 0.15, blue: 0.13)
    var cloth: Color {
        switch (woman, child) {
        case (false, false): Color(red: 0.15, green: 0.47, blue: 0.33)
        case (true, false): Color(red: 0.36, green: 0.42, blue: 0.62)
        case (false, true): Color(red: 0.20, green: 0.53, blue: 0.62)
        case (true, true): Color(red: 0.66, green: 0.36, blue: 0.52)
        }
    }
    var clothFar: Color {
        switch (woman, child) {
        case (false, false): Color(red: 0.10, green: 0.35, blue: 0.24)
        case (true, false): Color(red: 0.27, green: 0.32, blue: 0.50)
        case (false, true): Color(red: 0.14, green: 0.41, blue: 0.49)
        case (true, true): Color(red: 0.52, green: 0.27, blue: 0.40)
        }
    }
    /// The trousers, and the scarf of a woman or girl.
    var second: Color {
        guard woman else { return Color(red: 0.86, green: 0.83, blue: 0.75) }
        return child ? Color(red: 0.93, green: 0.76, blue: 0.82) : Color(red: 0.73, green: 0.78, blue: 0.92)
    }
    let secondFar = Color(red: 0.71, green: 0.67, blue: 0.58)
    /// Where the hair is cut shorter, above the neck and at the ears.
    let hairShort = Color(red: 0.45, green: 0.33, blue: 0.27)
    let cap = Color(red: 0.97, green: 0.95, blue: 0.90)
    let capShade = Color(red: 0.83, green: 0.79, blue: 0.70)
    let thread = Color(red: 0.74, green: 0.56, blue: 0.24)
}

/// The figure at a place in a list of poses: 2.5 is halfway from the third to the fourth. Animates between places.
struct SalahFigure: View, Animatable {
    let poses: [SalahPose]
    var position: Double
    let person: SalahPerson
    /// On a prayer mat with the Ka'bah ahead, or at the tap for wudu.
    var onMat = true
    /// The other end of the movement at each place, for wudu.
    var others: [SalahPose] = []

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// When the figure came to rest, which is when its own movement starts.
    @State private var restedAt: Date?

    nonisolated var animatableData: Double {
        get { position }
        set { position = newValue }
    }

    static func pose(_ poses: [SalahPose], at position: Double) -> SalahPose {
        guard let last = poses.indices.last else { return .named("stand", woman: false) }
        let place = min(max(position, 0), Double(last))
        let from = Int(place)
        return .between(poses[from], poses[min(from + 1, last)], place - Double(from))
    }

    private var place: Int? {
        let near = position.rounded()
        return abs(near - position) < 0.001 && others.indices.contains(Int(near)) ? Int(near) : nil
    }

    /// Back and forth with a stop at each end.
    private func swing(_ seconds: Double) -> Double {
        let part = (seconds / 3.2).truncatingRemainder(dividingBy: 1) * 4
        let line = part < 1 ? 0 : part < 2 ? part - 1 : part < 3 ? 1 : 4 - part
        return line * line * (3 - 2 * line)
    }

    var body: some View {
        let still = Self.pose(poses, at: position)
        let other = place.map { others[$0] }
        let moves = other != nil && (other != still || still.tap > 0) && !reduceMotion
        TimelineView(.animation(paused: !moves)) { time in
            Canvas { context, size in
                let side = min(size.width, size.height)
                context.translateBy(x: (size.width - side) / 2, y: (size.height - side) / 2)
                context.scaleBy(x: side, y: side)
                if onMat { mat(in: context) }
                context.concatenate(person.placing(washing: !onMat))
                var pose = still
                if moves, let other, let restedAt {
                    pose = .between(still, other, swing(max(0, time.date.timeIntervalSince(restedAt))))
                }
                draw(pose, in: context, seconds: time.date.timeIntervalSinceReferenceDate)
            }
        }
        .onChange(of: place, initial: true) { restedAt = place == nil ? nil : .now }
    }

    // MARK: Drawing

    private func draw(_ pose: SalahPose, in context: GraphicsContext, seconds: Double) {
        if !onMat { washPlace(in: context) }
        let shift = -0.018 // the far side, a little behind
        func far(_ point: CGPoint) -> CGPoint { CGPoint(x: point.x + shift, y: point.y) }

        // The far arm and leg.
        arm(pose.shoulder, pose.elbowF, pose.handF, 0.046, person.clothFar, person.skinFar, in: context)
        hand(pose.elbowF, pose.handF, person.skinFar, in: context)
        leg(pose, far: true, move: far, in: context)

        // The near leg, then the clothes over it.
        leg(pose, far: false, move: { $0 }, in: context)
        let hem = person.woman ? 1.0 : 0.78
        let end = mix(pose.hip, pose.knee, hem)
        taper(pose.hip, 0.060, end, person.woman ? 0.056 : 0.053, person.cloth, in: context)
        if person.woman { taper(pose.knee, 0.056, mix(pose.knee, pose.ankle, 0.86), 0.050, person.cloth, in: context) }
        taper(pose.hip, 0.060, mix(pose.hip, pose.shoulder, 0.97), 0.052, person.cloth, in: context)

        head(pose, in: context)

        // A darker edge, so the arm stands out from the body.
        limb([pose.shoulder, mix(pose.elbow, pose.hand, onMat ? 0 : -0.08)] + (onMat ? [mix(pose.elbow, pose.hand, 0.80)] : []),
             0.051, person.clothFar, in: context)
        hand(pose.elbow, pose.hand, person.skin, in: context)
        arm(pose.shoulder, pose.elbow, mix(pose.elbow, pose.hand, 0.80), 0.044, person.cloth, person.skin, in: context)
        if onMat { band(mix(pose.elbow, pose.hand, 0.90), along: pose.elbow, pose.hand, 0.040, in: context) }
        if pose.finger > 0.02 {
            let tip = CGPoint(x: pose.hand.x + 0.040, y: pose.hand.y - 0.045 * pose.finger)
            limb([pose.hand, tip], 0.013, person.skin, in: context)
        }
        if pose.tap > 0.7 { water(pose, in: context, seconds: seconds) }
    }

    /// A palm, with the fingers together and the thumb.
    private func hand(_ elbow: CGPoint, _ hand: CGPoint, _ skin: Color, in context: GraphicsContext) {
        let length = max(hypot(hand.x - elbow.x, hand.y - elbow.y), 0.001)
        let along = CGPoint(x: (hand.x - elbow.x) / length, y: (hand.y - elbow.y) / length)
        func at(_ forward: Double, _ side: Double) -> CGPoint {
            CGPoint(x: hand.x + along.x * forward + along.y * side, y: hand.y + along.y * forward - along.x * side)
        }
        limb([at(-0.030, 0), at(0, 0)], 0.030, skin, in: context)
        limb([at(-0.002, 0), at(0.020, 0)], 0.033, skin, in: context)
        limb([at(-0.008, 0.008), at(0.008, 0.019)], 0.014, skin, in: context)
    }

    /// The trim at a cuff, across a sleeve.
    private func band(_ center: CGPoint, along a: CGPoint, _ b: CGPoint, _ width: Double, in context: GraphicsContext) {
        let angle = atan2(b.y - a.y, b.x - a.x) + .pi / 2
        let half = width / 2
        var path = Path()
        path.move(to: CGPoint(x: center.x + cos(angle) * half, y: center.y + sin(angle) * half))
        path.addLine(to: CGPoint(x: center.x - cos(angle) * half, y: center.y - sin(angle) * half))
        context.stroke(path, with: .color(person.woman ? person.clothFar : person.cap), style: StrokeStyle(lineWidth: 0.009, lineCap: .round))
    }

    /// The sleeves are rolled up to the elbow for wudu.
    private func arm(_ shoulder: CGPoint, _ elbow: CGPoint, _ hand: CGPoint, _ width: Double, _ cloth: Color, _ skin: Color, in context: GraphicsContext) {
        if onMat {
            limb([shoulder, elbow, hand], width, cloth, in: context)
        } else {
            limb([shoulder, elbow, hand], width * 0.84, skin, in: context)
            limb([shoulder, mix(shoulder, elbow, 0.86)], width, cloth, in: context)
        }
    }

    private func leg(_ pose: SalahPose, far: Bool, move: (CGPoint) -> CGPoint, in context: GraphicsContext) {
        let skin = far ? person.skinFar : person.skin
        let color = person.woman ? (far ? person.clothFar : person.cloth) : (far ? person.secondFar : person.second)
        let rest = SalahPose.seated, lift = far ? pose.lift : 0
        let hip = move(pose.hip), knee = move(mix(pose.knee, rest.knee, lift))
        let ankle = move(mix(pose.ankle, rest.ankle, lift)), toe = move(mix(pose.toe, rest.toe, lift))
        limb([ankle, toe], 0.034, skin, in: context)
        if person.woman {
            limb([hip, knee, mix(knee, ankle, 0.9)], 0.060, color, in: context)
        } else {
            // A shalwar: loose, and gathered at the ankle. Rolled up a little for wudu.
            limb([mix(knee, ankle, 0.5), ankle], 0.036, skin, in: context)
            taper(hip, 0.038, knee, 0.037, color, in: context)
            taper(knee, 0.037, mix(knee, ankle, onMat ? 0.86 : 0.62), 0.024, color, in: context)
        }
    }

    private func head(_ pose: SalahPose, in context: GraphicsContext) {
        let center = pose.headCenter
        limb([mix(pose.shoulder, pose.neck, 0.6), mix(pose.neck, center, 0.5)], 0.040, person.woman ? person.second : person.skinFar, in: context)
        if person.woman {
            taper(center, 0.050, mix(pose.shoulder, pose.hip, 0.12), 0.058, person.second, in: context)
        } else { // the collar
            limb([mix(pose.shoulder, pose.neck, 0.35), mix(pose.shoulder, pose.neck, 0.72)], 0.050, person.clothFar, in: context)
            band(mix(pose.shoulder, pose.neck, 0.98), along: pose.shoulder, pose.neck, 0.044, in: context)
        }

        // In the head's own frame, in thousandths: up is towards the crown, and the face looks along x.
        var own = context
        own.translateBy(x: center.x, y: center.y)
        own.rotate(by: .degrees(90 - pose.head))
        own.scaleBy(x: 0.001, y: 0.001)
        if person.child { own.translateBy(x: 0, y: -9); own.scaleBy(x: 1.28, y: 1.28) }
        if person.woman { scarf(pose.turn, in: own) } else { boyOrMan(pose.turn, in: own) }
    }

    private func oval(_ x: Double, _ y: Double, _ width: Double, _ height: Double) -> Path {
        Path(ellipseIn: CGRect(x: x - width / 2, y: y - height / 2, width: width, height: height))
    }

    /// The only feature of the face: its outline from the side, and a soft line from the front.
    private func nose(_ turn: Double, in own: GraphicsContext) {
        let out = max(0, 1 - abs(turn) * 2.4) // how far it still stands out from the face
        if out > 0 {
            let edge = person.woman ? 47 - 30 * abs(turn) : 45
            var side = Path()
            side.move(to: CGPoint(x: edge, y: -14))
            side.addQuadCurve(to: CGPoint(x: edge + 17 * out, y: 7), control: CGPoint(x: edge + 7 * out, y: -5))
            side.addQuadCurve(to: CGPoint(x: edge + 13 * out, y: 14), control: CGPoint(x: edge + 20 * out, y: 13))
            side.addQuadCurve(to: CGPoint(x: edge - 1, y: 19), control: CGPoint(x: edge + 5 * out, y: 14))
            side.addLine(to: CGPoint(x: edge - 12, y: 4))
            side.closeSubpath()
            own.fill(side, with: .color(person.skin))
        }
        if turn > 0.4 {
            var under = Path()
            let x = 22 * (1 - turn)
            under.move(to: CGPoint(x: x + 2, y: -7))
            under.addQuadCurve(to: CGPoint(x: x + 8, y: 9), control: CGPoint(x: x + 4, y: 2))
            under.addQuadCurve(to: CGPoint(x: x - 4, y: 13), control: CGPoint(x: x + 8, y: 15))
            own.stroke(under, with: .color(person.skinFar.opacity((turn - 0.4) / 0.6)), style: StrokeStyle(lineWidth: 3.5, lineCap: .round, lineJoin: .round))
        }
    }

    private func scarf(_ turn: Double, in own: GraphicsContext) {
        own.fill(oval(0, 0, 116, 116), with: .color(person.second))
        var face = own
        face.clip(to: oval(0, 0, 104, 104))
        // From the side the face fills the front. It slides to the middle as the person turns to us, and out of
        // sight as they turn away.
        let middle = turn >= 0 ? 30 * (1 - turn) : 30 - 95 * turn
        face.fill(oval(middle, 5, 68, 78), with: .color(person.clothFar.opacity(0.35)))
        face.fill(oval(middle, 5, 60, 70), with: .color(person.skin))
        nose(turn, in: own)
    }

    /// Three outlines of the same points, seen from the side, from the front and from behind, and what is between them.
    private func outline(_ turn: Double, side: [(Double, Double)], front: [(Double, Double)], back: [(Double, Double)]) -> Path {
        let to = turn >= 0 ? front : back
        let t = abs(turn)
        var path = Path()
        path.addLines(zip(side, to).map { CGPoint(x: $0.0 + ($1.0 - $0.0) * t, y: $0.1 + ($1.1 - $0.1) * t) })
        path.closeSubpath()
        return path
    }

    private func boyOrMan(_ turn: Double, in own: GraphicsContext) {
        func ear(_ x: Double, _ skin: Color) {
            own.fill(oval(x, 6, 17, 25), with: .color(skin))
            own.fill(oval(x + 1, 6, 8, 14), with: .color(person.skinFar))
        }
        // The ear on the other side only shows once the head is turned.
        ear((turn >= 0 ? 1 : -1) * (28 + 24 * abs(turn)), person.skin)

        var shape = oval(0, -2, 104, 102)
        shape.addPath(oval(8 * (1 - abs(turn)), 14, 84, 84))
        own.fill(shape, with: .color(person.skin))
        nose(turn, in: own)
        let round = StrokeStyle(lineWidth: 5, lineCap: .round, lineJoin: .round)

        // Short hair: a clean line at the forehead and temple, a sideburn, and shorter round the ear and neck.
        let hair = outline(turn,
                           side: [(64, -27), (27, -25), (20, -10), (14, 8), (6, 8), (-8, -4), (-20, 14), (-26, 36), (-64, 36), (-72, -72), (72, -72)],
                           front: [(64, 6), (47, 6), (44, -12), (38, -26), (12, -29), (-12, -29), (-38, -26), (-47, 6), (-64, 6), (-72, -72), (72, -72)],
                           back: [(64, 14), (45, 18), (40, 32), (28, 38), (12, 39), (-12, 39), (-32, 37), (-44, 18), (-64, 14), (-72, -72), (72, -72)])
        let shade = GraphicsContext.Shading.linearGradient(Gradient(stops: [.init(color: person.hair, location: 0), .init(color: person.hairShort, location: 1)]),
                                                           startPoint: CGPoint(x: 0, y: -6), endPoint: CGPoint(x: 0, y: 40))
        var locks = own
        var scalp = oval(0, -3, 108, 106)
        if !onMat { scalp.addPath(oval(12 * (1 - abs(turn)), -40, 78, 38)) } // fuller on top, seen without the cap
        locks.clip(to: scalp)
        locks.fill(hair, with: shade)
        locks.stroke(hair, with: shade, style: round)
        ear(-6 - 46 * turn, person.skin)
        guard onMat else { return } // the cap comes off for wudu, to wipe the head

        var cap = Path()
        cap.move(to: CGPoint(x: -54, y: -15))
        cap.addCurve(to: CGPoint(x: -34, y: -64), control1: CGPoint(x: -56, y: -44), control2: CGPoint(x: -50, y: -62))
        cap.addQuadCurve(to: CGPoint(x: 34, y: -66), control: CGPoint(x: 0, y: -71))
        cap.addCurve(to: CGPoint(x: 53, y: -23), control1: CGPoint(x: 50, y: -64), control2: CGPoint(x: 55, y: -48))
        cap.addQuadCurve(to: CGPoint(x: -54, y: -15), control: CGPoint(x: 0, y: -13))
        own.fill(cap, with: .linearGradient(Gradient(colors: [person.capShade, person.cap, person.cap]),
                                            startPoint: CGPoint(x: -56, y: 0), endPoint: CGPoint(x: 30, y: -20)))
        var stitched = own
        stitched.clip(to: cap)
        var edge = Path()
        edge.move(to: CGPoint(x: -58, y: -20))
        edge.addQuadCurve(to: CGPoint(x: 58, y: -29), control: CGPoint(x: 0, y: -19))
        stitched.stroke(edge, with: .color(person.thread), style: StrokeStyle(lineWidth: 5, lineCap: .round, dash: [0.1, 9]))
        stitched.stroke(edge.offsetBy(dx: 0, dy: -9), with: .color(person.thread), lineWidth: 1.6)
        own.stroke(cap, with: .color(person.capShade), lineWidth: 2)
    }

    private func mat(in context: GraphicsContext) {
        let ground = SalahPose.ground
        context.fill(Path(roundedRect: CGRect(x: 0.12, y: ground - 0.002, width: 0.74, height: 0.028), cornerRadius: 0.010),
                     with: .color(Color(red: 0.60, green: 0.22, blue: 0.22)))
        context.fill(Path(roundedRect: CGRect(x: 0.14, y: ground + 0.008, width: 0.70, height: 0.007), cornerRadius: 0.003),
                     with: .color(Color(red: 0.90, green: 0.74, blue: 0.42)))
        let kaabah = CGRect(x: 0.90, y: ground - 0.055, width: 0.075, height: 0.080)
        context.fill(Path(roundedRect: kaabah, cornerRadius: 0.004), with: .color(Color(red: 0.13, green: 0.13, blue: 0.14)))
        context.stroke(Path(roundedRect: kaabah, cornerRadius: 0.004), with: .color(.secondary.opacity(0.6)), lineWidth: 0.003) // seen in dark mode
        context.fill(Path(CGRect(x: kaabah.minX, y: kaabah.minY + 0.016, width: kaabah.width, height: 0.009)),
                     with: .color(Color(red: 0.90, green: 0.74, blue: 0.42)))
    }

    /// The floor, the stool, and the tap on a tiled wall.
    private func washPlace(in context: GraphicsContext) {
        let ground = SalahPose.ground, spout = SalahPose.spout
        let stone = Color(red: 0.62, green: 0.66, blue: 0.68)
        context.fill(Path(roundedRect: CGRect(x: 0.10, y: ground, width: 0.74, height: 0.014), cornerRadius: 0.006), with: .color(stone))
        context.fill(Path(roundedRect: CGRect(x: spout.x - 0.06, y: ground + 0.002, width: 0.15, height: 0.007), cornerRadius: 0.003),
                     with: .color(Color(red: 0.30, green: 0.36, blue: 0.40))) // the drain

        let wall = CGRect(x: 0.735, y: 0.42, width: 0.085, height: ground - 0.42)
        context.fill(Path(roundedRect: wall, cornerRadius: 0.010), with: .color(Color(red: 0.72, green: 0.84, blue: 0.86)))
        var joints = Path()
        for row in 1..<6 {
            let y = wall.minY + wall.height * Double(row) / 6
            joints.move(to: CGPoint(x: wall.minX, y: y)); joints.addLine(to: CGPoint(x: wall.maxX, y: y))
        }
        joints.move(to: CGPoint(x: wall.midX, y: wall.minY)); joints.addLine(to: CGPoint(x: wall.midX, y: wall.maxY))
        context.stroke(joints, with: .color(.white.opacity(0.75)), lineWidth: 0.004)

        let metal = Color(red: 0.55, green: 0.59, blue: 0.63), light = Color(red: 0.80, green: 0.83, blue: 0.86)
        let level = spout.y - 0.045
        limb([CGPoint(x: 0.735, y: level), CGPoint(x: spout.x + 0.012, y: level), CGPoint(x: spout.x, y: level + 0.012), CGPoint(x: spout.x, y: spout.y - 0.008)],
             0.026, metal, in: context)
        limb([CGPoint(x: 0.725, y: level - 0.006), CGPoint(x: spout.x + 0.016, y: level - 0.006)], 0.005, light, in: context)
        limb([CGPoint(x: 0.735, y: level - 0.022), CGPoint(x: 0.735, y: level + 0.022)], 0.012, metal, in: context)
        limb([CGPoint(x: 0.665, y: level), CGPoint(x: 0.665, y: level - 0.036)], 0.011, metal, in: context)
        limb([CGPoint(x: 0.640, y: level - 0.040), CGPoint(x: 0.690, y: level - 0.040)], 0.013, metal, in: context)

        let wood = Color(red: 0.62, green: 0.47, blue: 0.33), top = SalahPose.seat.y + 0.058
        for x in [-0.055, 0.055] {
            limb([CGPoint(x: SalahPose.seat.x + x * 0.8, y: top), CGPoint(x: SalahPose.seat.x + x, y: ground - 0.008)], 0.016, wood.opacity(0.85), in: context)
        }
        context.fill(Path(roundedRect: CGRect(x: SalahPose.seat.x - 0.078, y: top, width: 0.156, height: 0.022), cornerRadius: 0.009), with: .color(wood))
    }

    /// The stream from the tap down to the hands or foot, and the drops that fall from there.
    private func water(_ pose: SalahPose, in context: GraphicsContext, seconds: Double) {
        let blue = Color(red: 0.25, green: 0.60, blue: 0.88)
        let x = SalahPose.spout.x, top = SalahPose.spout.y + 0.006
        let near = [pose.hand, pose.handF].filter { abs($0.x - x) < 0.055 }.map(\.y).min()
        let end = max(top + 0.02, (near ?? SalahPose.ground - 0.02) - 0.010)
        limb([CGPoint(x: x, y: top), CGPoint(x: x, y: end)], 0.015, blue.opacity(0.75), in: context)
        var shine = Path()
        shine.move(to: CGPoint(x: x - 0.002, y: top))
        shine.addLine(to: CGPoint(x: x - 0.002, y: end))
        context.stroke(shine, with: .color(.white.opacity(0.8)),
                       style: StrokeStyle(lineWidth: 0.004, lineCap: .round, dash: [0.016, 0.022], dashPhase: -(seconds * 0.35).truncatingRemainder(dividingBy: 0.038)))
        // Shapes this small are drawn square in a 0 to 1 space, so these are drawn in a larger one.
        var large = context
        large.scaleBy(x: 0.001, y: 0.001)
        for index in 0..<9 {
            let place = (seconds * 1.3 + Double(index) / 9).truncatingRemainder(dividingBy: 1)
            let side = (Double(index % 5) - 2) * 0.016
            let y = end + 0.02 + (SalahPose.ground - end - 0.02) * place * place
            let size = 0.010 + 0.004 * Double(index % 3)
            large.fill(Path(ellipseIn: CGRect(x: (x + side * (0.5 + place) - size / 2) * 1000, y: (y - size) * 1000, width: size * 1000, height: size * 1350)),
                       with: .color(blue.opacity(0.95 - place * 0.4)))
        }
    }

    private func mix(_ a: CGPoint, _ b: CGPoint, _ t: Double) -> CGPoint {
        CGPoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t)
    }

    private func limb(_ points: [CGPoint], _ width: Double, _ color: Color, in context: GraphicsContext) {
        var path = Path()
        path.addLines(points)
        context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
    }

    private func dot(_ center: CGPoint, _ radius: Double, _ color: Color, in context: GraphicsContext) {
        context.fill(Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)), with: .color(color))
    }

    /// Two circles and everything between them.
    private func taper(_ a: CGPoint, _ ra: Double, _ b: CGPoint, _ rb: Double, _ color: Color, in context: GraphicsContext) {
        dot(a, ra, color, in: context)
        dot(b, rb, color, in: context)
        let angle = atan2(b.y - a.y, b.x - a.x) + .pi / 2
        var side = Path()
        side.move(to: CGPoint(x: a.x + cos(angle) * ra, y: a.y + sin(angle) * ra))
        side.addLine(to: CGPoint(x: b.x + cos(angle) * rb, y: b.y + sin(angle) * rb))
        side.addLine(to: CGPoint(x: b.x - cos(angle) * rb, y: b.y - sin(angle) * rb))
        side.addLine(to: CGPoint(x: a.x - cos(angle) * ra, y: a.y - sin(angle) * ra))
        side.closeSubpath()
        context.fill(side, with: .color(color))
    }
}
