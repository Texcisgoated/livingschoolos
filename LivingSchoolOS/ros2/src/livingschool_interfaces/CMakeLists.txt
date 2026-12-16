cmake_minimum_required(VERSION 3.8)
project(livingschool_interfaces)
find_package(ament_cmake REQUIRED)
find_package(rosidl_default_generators REQUIRED)
rosidl_generate_interfaces(${PROJECT_NAME}
  "msg/ConversationState.msg"
  "msg/ConversationResult.msg"
  "msg/LanguageRoute.msg"
  "msg/PresenceState.msg"
  "msg/SpeechStatus.msg"
  "srv/CancelRequest.srv"
  "srv/HealthCheck.srv"
  "action/GenerateSpeech.action"
  "action/GenerateResponse.action"
  "action/Transcribe.action"
)
ament_export_dependencies(rosidl_default_runtime)
ament_package()
