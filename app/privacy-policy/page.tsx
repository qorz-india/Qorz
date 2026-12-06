import PolicyLayout from "../policies/PolicyLayout";

export default function PrivacyPolicyPage() {
  return <PolicyLayout title="Privacy Policy" summary="How QORZ handles account, booking, location and trip information.">
    <h2>1. Information QORZ processes</h2>
    <p>Depending on the services you use, QORZ may process your name, mobile number and verification status, optional email, profile details, booking history, pickup and destination details, and support communications.</p>
    <p>When you use location and trip features, the app may process device location, pickup/drop coordinates, route information and trip GPS points. Location is used to identify places, estimate routes, coordinate a pickup and support trip operations.</p>
    <p>The app may also process technical and notification information needed to keep the service secure and deliver booking updates.</p>
    <h2>2. How information is used</h2>
    <ul><li>Create and maintain customer accounts.</li><li>Calculate booking estimates and coordinate available Hero partners.</li><li>Show pickup, destination, route, trip status and trip records.</li><li>Support customer service, safety, fraud prevention and dispute handling.</li><li>Maintain service reliability, security and legally required records.</li></ul>
    <h2>3. Location and maps</h2>
    <p>Location access is used when you request current-location or trip features. Place-search and route requests may be processed by mapping and routing services used by QORZ, including OpenStreetMap-based place and route services. You can manage device location permissions in your device settings; some booking features may not work without location access or manually selected locations.</p>
    <h2>4. Sharing</h2>
    <p>Information necessary to complete a booking, such as your name, contact details, pickup and destination, may be shared with the assigned Hero partner. QORZ may use hosting, database, mapping, notification and other technology providers to operate the app. Information may also be disclosed where required by law or to protect users and the service.</p>
    <h2>5. Security and retention</h2>
    <p>QORZ uses account access controls and database permissions intended to restrict access to personal information. No online service can guarantee absolute security. Information is retained for as long as needed to operate bookings, resolve disputes, meet legal obligations and protect the service. Exact retention periods must be confirmed in QORZ's final data-retention schedule.</p>
    <h2>6. Your choices and requests</h2>
    <p>You can manage device permissions and keep your profile details accurate. Requests to access, correct or delete personal information should be handled through the official QORZ support and grievance channel once published. Certain booking, safety or legally required records may need to be retained.</p>
    <h2>7. Children</h2><p>The customer service is intended for people legally able to make a booking contract. A parent or guardian should not create an account for a child to independently use the service.</p>
    <h2>8. Contact and grievance</h2><p>QORZ must publish its legal entity name, registered address, privacy contact and grievance officer details here before launch. These details have not been provided in the project configuration and are intentionally not guessed.</p>
  </PolicyLayout>;
}
