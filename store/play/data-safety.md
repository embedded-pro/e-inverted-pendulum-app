# Data safety form: answers

Answers for the Google Play Console, *App content* > *Data safety*. They follow from the app as it is:
no internet permission, no analytics, no crash reporting, no account. See the
[privacy policy](privacy-policy.md).

| Question                                                              | Answer                              |
|-----------------------------------------------------------------------|-------------------------------------|
| Does your app collect or share any of the required user data types?   | No                                  |
| Is all of the user data collected by your app encrypted in transit?   | Not asked when no data is collected |
| Do you provide a way for users to request that their data is deleted? | Not asked when no data is collected |

Why "no" holds:

- Google counts data as collected only when it leaves the phone. Without the internet permission,
  nothing leaves the phone except Bluetooth traffic to the robot the user chose.
- The location permission on Android 11 and earlier is for the Bluetooth scan only. No location is read.

Check again before each release that adds a dependency or a permission. An analytics or crash library,
or the internet permission, changes these answers.
