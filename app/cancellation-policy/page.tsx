import PolicyLayout from "../policies/PolicyLayout";

export default function CancellationPolicyPage() {
  return <PolicyLayout title="Cancellation Policy" summary="Current customer cancellation rules shown in the QORZ app.">
    <h2>1. Before the Hero partner arrives</h2><p>No cancellation fee applies if you cancel before the driver reaches the pickup location.</p>
    <h2>2. After the Hero partner arrives</h2><p>A ₹30 cancellation fee applies if you cancel after the driver reaches the pickup location. The app should show the applicable charge before you confirm cancellation.</p>
    <h2>3. If the Hero partner cancels or does not arrive</h2><p>No customer cancellation fee applies if the Hero partner cancels or does not arrive.</p>
    <h2>4. If no partner accepts an instant cab request</h2><p>No cancellation fee applies if no driver accepts an instant cab request within one minute.</p>
    <h2>5. Scheduled bookings and refunds</h2><p>The project does not yet contain owner-approved cancellation windows for scheduled bookings, a complete prepaid-refund policy or a confirmed refund processing timeline. These rules must be supplied and published before scheduled/prepaid services are launched.</p>
    <h2>6. Disputes and support</h2><p>If a cancellation fee appears incorrect, keep the booking ID and contact QORZ through the official support channel once its verified email/phone details are published. The legal entity and grievance officer contact must be added before public launch.</p>
  </PolicyLayout>;
}
