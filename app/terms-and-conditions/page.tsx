import PolicyLayout from "../policies/PolicyLayout";

export default function TermsPage() {
  return <PolicyLayout title="Terms & Conditions" summary="Rules for using QORZ customer booking and trip services.">
    <h2>1. Using QORZ</h2><p>By using QORZ, you agree to provide accurate account, contact, pickup, destination and scheduling information. You are responsible for keeping your phone available for booking and trip communication.</p>
    <h2>2. Booking and availability</h2><p>A fare estimate or booking request is not a guarantee that a Hero partner is available. A booking is confirmed when the app displays the applicable confirmation and partner details. Scheduled bookings remain subject to partner availability and confirmation.</p>
    <h2>3. Fares and trip charges</h2><p>The app displays an estimated fare using the active QORZ fare card. The final trip bill may use recorded trip distance and duration, applicable minimum fares, included kilometres or hours, extra distance or time, waiting charges and the service-specific outstation allowance or minimum billing rules.</p>
    <p>Tolls, parking, permits and other actual third-party charges may be additional where the booking details state that they apply. Review the fare breakdown before paying. QORZ should publish a complete fare schedule and applicable taxes before public launch.</p>
    <h2>4. Customer responsibilities</h2><ul><li>Be ready at the selected pickup point and provide accurate destination details.</li><li>Check the partner and vehicle details shown in the app.</li><li>Share the trip-start OTP only with the assigned Hero partner when you are ready to begin the trip.</li><li>Do not use the service for unlawful, unsafe or abusive activity.</li></ul>
    <h2>5. Cancellations</h2><p>Cancellation charges depend on the booking status and the driver's arrival status. See the separate Cancellation Policy for the currently configured rules.</p>
    <h2>6. Payments and refunds</h2><p>Use the payment method shown for your booking. Payment gateway processing, refunds and settlement timelines must be confirmed and published before any prepaid payment method is enabled. Do not treat a payment screenshot or an unverified client-side message as proof of payment.</p>
    <h2>7. Service interruptions and support</h2><p>Location, mobile networks, maps and notification services may be unavailable or delayed. QORZ may pause or restrict access to protect users, partners or the platform. Official support and grievance contact details must be added before public launch.</p>
    <h2>8. Legal information</h2><p>The QORZ legal entity name, registered address, governing-law details and dispute-resolution contact must be completed by the owner and reviewed by qualified counsel before these terms are published as final.</p>
  </PolicyLayout>;
}
